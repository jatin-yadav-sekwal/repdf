package com.pdfshelf.pdf

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * Reads the table of contents (the PDF "outline") straight out of the file.
 *
 * `androidx.pdf` renders pages but exposes no outline API, and the platform's `PdfRenderer` has
 * none either, so this walks the document itself: cross-reference tables *and* xref streams,
 * object streams, the page tree, and finally the `/Outlines` linked list.
 *
 * It is deliberately forgiving. A PDF in the wild has a broken xref often enough that a strict
 * reader would give up on files that every other viewer opens, so anything unparseable falls back
 * to scanning the file for `n g obj` headers, and anything still unresolved just yields no list —
 * the reader then hides the contents button instead of showing an empty panel.
 */
object PdfOutlineReader {

    /** Returns the outline tree, or an empty list when the document has none. */
    fun read(bytes: ByteArray): List<OutlineEntry> =
        runCatching { Parser(bytes).outline() }.getOrDefault(emptyList())
}

private class Parser(private val data: ByteArray) {

    // ---------------------------------------------------------------- object model

    private sealed interface Obj
    private class NameObj(val value: String) : Obj
    private class StrObj(val bytes: ByteArray) : Obj
    private class NumObj(val value: Double) : Obj
    private class BoolObj(val value: Boolean) : Obj
    private class RefObj(val num: Int, val gen: Int) : Obj
    private class ArrObj(val items: List<Obj>) : Obj
    private class DictObj(val map: Map<String, Obj>) : Obj
    private class StreamObj(val dict: DictObj, val raw: ByteArray) : Obj
    private data object NullObj : Obj

    private sealed interface XrefEntry {
        class File(val offset: Long) : XrefEntry
        class InStream(val stream: Int, val index: Int) : XrefEntry
    }

    // ---------------------------------------------------------------- state

    private val xref = HashMap<Int, XrefEntry>()
    private val cache = HashMap<Int, Obj?>()
    private var trailer: DictObj? = null
    private var built = false
    private var encrypted = false

    private val objStreamsDecoded = HashMap<Int, ByteArray>()
    private val objStreamOffsets = HashMap<Int, IntArray>()
    private val objStreamFirst = HashMap<Int, Int>()
    private val objStreamMember = HashMap<Int, Pair<Int, Int>>()

    // ---------------------------------------------------------------- entry point

    fun outline(): List<OutlineEntry> {
        if (!build()) return emptyList()
        if (encrypted) return emptyList()
        val catalog = catalog() ?: return emptyList()

        val outlines = resolve(catalog.map["Outlines"]) as? DictObj ?: return emptyList()
        val first = outlines.map["First"] ?: return emptyList()

        val pages = pageNumbers()
        val visited = HashSet<Int>()
        val result = mutableListOf<OutlineEntry>()
        readSiblings(first, 0, pages, visited, result)
        return result
    }

    // ---------------------------------------------------------------- document setup

    private fun build(): Boolean {
        if (built) return true
        built = true
        val start = findStartXref()
        if (start != null) runCatching { readXrefChain(start, 0) }
        encrypted = trailer?.map?.get("Encrypt") != null

        if (catalog() == null) {
            runCatching { rebuild() }
            encrypted = trailer?.map?.get("Encrypt") != null
        }
        return catalog() != null
    }

    private fun catalog(): DictObj? {
        val root = trailer?.map?.get("Root") ?: return null
        val dict = resolve(root) as? DictObj ?: return null
        if (dict.map["Pages"] == null) return null
        return dict
    }

    private fun findStartXref(): Long? {
        val window = 4096
        val from = maxOf(0, data.size - window)
        val text = String(data, from, data.size - from, Charsets.ISO_8859_1)
        val at = text.lastIndexOf("startxref")
        if (at < 0) return null
        return readIntLoose(data, from + at + 9)?.first?.toLong()
    }

    private fun readXrefChain(offset: Long, depth: Int) {
        if (depth > 12) return
        val pos = offset.toInt()
        if (pos <= 0 || pos >= data.size) return

        val p = skipWsAt(pos)
        if (matches(p, "xref")) {
            readClassicXref(p + 4, depth)
            return
        }
        val (obj, _) = parseValueAt(p) ?: return
        val stream = obj as? StreamObj ?: return
        readXrefStream(stream, depth)
    }

    private fun readClassicXref(from: Int, depth: Int) {
        var p = from
        while (true) {
            p = skipWsAt(p)
            if (p >= data.size) return
            if (matches(p, "trailer")) {
                p += 7
                break
            }
            val startNum = readIntLoose(data, p) ?: return
            val count = readIntLoose(data, startNum.second) ?: return
            p = count.second
            for (k in 0 until count.first.coerceIn(0, 2_000_000)) {
                p = skipWsAt(p)
                val off = readIntLoose(data, p) ?: return
                val gen = readIntLoose(data, off.second) ?: return
                p = skipWsAt(gen.second)
                val type = if (p < data.size) (data[p].toInt() and 0xFF).toChar() else 'n'
                p += 1
                if (type == 'n' && off.first > 0) {
                    xref.putIfAbsent(startNum.first + k, XrefEntry.File(off.first.toLong()))
                }
            }
        }
        val (value, _) = parseValueAt(skipWsAt(p)) ?: return
        val dict = value as? DictObj ?: return
        mergeTrailer(dict)
        (dict.map["Prev"] as? NumObj)?.value?.toLong()?.let { readXrefChain(it, depth + 1) }
    }

    private fun readXrefStream(stream: StreamObj, depth: Int) {
        val dict = stream.dict
        val widths = (dict.map["W"] as? ArrObj)?.items
            ?.mapNotNull { (it as? NumObj)?.value?.toInt() }
            ?: return
        if (widths.size < 3) return
        val data0 = decodeStream(stream) ?: return
        val index = (dict.map["Index"] as? ArrObj)?.items
            ?.mapNotNull { (it as? NumObj)?.value?.toInt() }
            ?: listOf(0, (dict.map["Size"] as? NumObj)?.value?.toInt() ?: return)

        var pos = 0
        var pair = 0
        while (pair + 1 < index.size) {
            val startNum = index[pair]
            val count = index[pair + 1]
            pair += 2
            for (k in 0 until count) {
                if (pos + widths[0] + widths[1] + widths[2] > data0.size) break
                val f0 = readField(data0, pos, widths[0]).also { pos += widths[0] }
                val f1 = readField(data0, pos, widths[1]).also { pos += widths[1] }
                val f2 = readField(data0, pos, widths[2]).also { pos += widths[2] }
                val type = if (widths[0] == 0) 1L else f0
                when (type) {
                    1L -> if (f1 > 0) xref.putIfAbsent(startNum + k, XrefEntry.File(f1))
                    2L -> xref.putIfAbsent(startNum + k, XrefEntry.InStream(f1.toInt(), f2.toInt()))
                }
            }
        }
        mergeTrailer(dict)
        (dict.map["Prev"] as? NumObj)?.value?.toLong()?.let { readXrefChain(it, depth + 1) }
    }

    private fun mergeTrailer(dict: DictObj) {
        val current = trailer
        trailer = if (current == null) dict else DictObj(current.map + dict.map)
    }

    /** Brute-force recovery: scan for `n g obj` and for an old-style trailer. */
    private fun rebuild() {
        xref.clear()
        cache.clear()
        trailer = null

        var i = 0
        while (i < data.size - 8) {
            val c = data[i].toInt() and 0xFF
            if ((c in 0x30..0x39) && (i == 0 || isWhitespace(data[i - 1]) || data[i - 1] == '>'.code.toByte())) {
                val header = parseObjectHeader(i)
                if (header != null) {
                    xref[header.first] = XrefEntry.File(i.toLong())
                }
            }
            i++
        }

        // Trailer: prefer the last "trailer <<...>>" that still resolves a Root.
        var search = 0
        while (true) {
            val at = indexOf("trailer", search)
            if (at < 0) break
            val value = parseValueAt(skipWsAt(at + 7))?.first
            if (value is DictObj && value.map["Root"] != null) trailer = value
            search = at + 7
        }

        // Cross-reference streams carry the trailer as their own dictionary.
        if (trailer?.map?.get("Root") == null) {
            for ((num, entry) in xref.entries.toList()) {
                val e = entry as? XrefEntry.File ?: continue
                val stream = runCatching { parseIndirectAt(e.offset.toInt()) }.getOrNull() as? StreamObj ?: continue
                val type = stream.dict.map["Type"]
                if (type is NameObj && type.value == "XRef") {
                    mergeTrailer(stream.dict)
                    encrypted = encrypted || stream.dict.map["Encrypt"] != null
                }
            }
        }

        indexObjectStreams()
    }

    private fun indexObjectStreams() {
        for ((num, entry) in xref.entries.toList()) {
            val e = entry as? XrefEntry.File ?: continue
            val at = e.offset.toInt()
            if (at < 0 || at + 24 >= data.size) continue
            val head = String(data, at, minOf(240, data.size - at), Charsets.ISO_8859_1)
            if (!head.contains("/ObjStm")) continue
            runCatching { ensureObjectStream(num) }
        }
    }

    // ---------------------------------------------------------------- objects

    private fun resolve(value: Obj?): Obj? = when (value) {
        is RefObj -> getObject(value.num)
        else -> value
    }

    private fun getObject(num: Int): Obj? {
        if (cache.containsKey(num)) return cache[num]
        cache[num] = null
        var result: Obj? = null
        when (val entry = xref[num]) {
            is XrefEntry.File -> result = runCatching { parseIndirectAt(entry.offset.toInt()) }.getOrNull()
            is XrefEntry.InStream -> result = parseObjectStreamMember(entry.stream, entry.index)
            null -> objStreamMember[num]?.let { (stream, index) ->
                result = parseObjectStreamMember(stream, index)
            }
        }
        cache[num] = result
        return result
    }

    private fun parseObjectHeader(at: Int): Pair<Int, Int>? {
        val num = readIntLoose(data, at) ?: return null
        if (num.second >= data.size || !isWhitespace(data[num.second])) return null
        val gen = readIntLoose(data, skipWsAt(num.second)) ?: return null
        val kw = skipWsAt(gen.second)
        if (!matches(kw, "obj")) return null
        return num.first to (kw + 3)
    }

    private fun parseIndirectAt(offset: Int): Obj? {
        if (offset < 0 || offset >= data.size) return null
        val header = parseObjectHeader(offset) ?: return null
        val (value, next) = parseValueAt(header.second) ?: return null
        val dict = value as? DictObj ?: return value
        val afterDict = skipWsAt(next)
        if (!matches(afterDict, "stream")) return dict
        return readStreamObject(dict, afterDict)
    }

    private fun readStreamObject(dict: DictObj, atStreamKeyword: Int): StreamObj {
        var p = atStreamKeyword + 6
        if (p < data.size && data[p] == '\r'.code.toByte()) p++
        if (p < data.size && data[p] == '\n'.code.toByte()) p++
        val declared = when (val length = resolve(dict.map["Length"])) {
            is NumObj -> length.value.toInt()
            else -> -1
        }
        val end = if (declared in 0..(data.size - p) && matchesEndstream(p + declared)) {
            p + declared
        } else {
            indexOf("endstream", p).takeIf { it > p } ?: data.size
        }
        return StreamObj(dict, data.copyOfRange(p, minOf(end, data.size)))
    }

    private fun matchesEndstream(at: Int): Boolean {
        var p = at
        while (p < data.size && isWhitespace(data[p])) p++
        return matches(p, "endstream")
    }

    private fun ensureObjectStream(num: Int) {
        if (objStreamsDecoded.containsKey(num)) return
        val stream = getObject(num) as? StreamObj ?: return
        val count = (stream.dict.map["N"] as? NumObj)?.value?.toInt() ?: return
        val firstOffset = (stream.dict.map["First"] as? NumObj)?.value?.toInt() ?: return
        if (count <= 0 || count > 100_000) return
        val decoded = decodeStream(stream) ?: return

        val nums = IntArray(count)
        val offsets = IntArray(count)
        var p = 0
        for (k in 0 until count) {
            val n = readIntLoose(decoded, p) ?: return
            val o = readIntLoose(decoded, n.second) ?: return
            nums[k] = n.first
            offsets[k] = o.first
            p = o.second
        }
        objStreamsDecoded[num] = decoded
        objStreamOffsets[num] = offsets
        objStreamFirst[num] = firstOffset
        for (k in 0 until count) {
            if (objStreamMember[nums[k]] == null) objStreamMember[nums[k]] = num to k
        }
    }

    private fun parseObjectStreamMember(stream: Int, index: Int): Obj? {
        ensureObjectStream(stream)
        val decoded = objStreamsDecoded[stream] ?: return null
        val offsets = objStreamOffsets[stream] ?: return null
        val first = objStreamFirst[stream] ?: return null
        val offset = offsets.getOrNull(index) ?: return null
        val at = first + offset
        if (at < 0 || at >= decoded.size) return null
        return parseValueAt(decoded, at)?.first
    }

    // ---------------------------------------------------------------- lexer

    private fun parseValueAt(start: Int): Pair<Obj, Int>? = parseValueAt(data, start)

    private fun parseValueAt(source: ByteArray, start: Int): Pair<Obj, Int>? {
        var p = start
        while (p < source.size && isWhitespace(source[p])) p++
        if (p >= source.size) return null
        return when ((source[p].toInt() and 0xFF).toChar()) {
            '<' -> if (p + 1 < source.size && source[p + 1] == '<'.code.toByte()) {
                parseDict(source, p)
            } else {
                parseHexString(source, p)
            }
            '[' -> parseArray(source, p)
            '(' -> parseLiteralString(source, p)
            '/' -> parseName(source, p)
            't', 'f', 'n' -> parseKeyword(source, p)
            else -> {
                val c = (source[p].toInt() and 0xFF).toChar()
                if (c.isDigit() || c == '-' || c == '+' || c == '.') parseNumberOrRef(source, p) else null
            }
        }
    }

    private fun parseDict(source: ByteArray, start: Int): Pair<Obj, Int>? {
        var p = start + 2
        val map = LinkedHashMap<String, Obj>()
        while (true) {
            while (p < source.size && isWhitespace(source[p])) p++
            if (p + 1 >= source.size) return null
            if (source[p] == '>'.code.toByte() && source[p + 1] == '>'.code.toByte()) {
                return DictObj(map) to (p + 2)
            }
            if (source[p] != '/'.code.toByte()) return null
            val (name, afterName) = parseName(source, p) ?: return null
            val (value, afterValue) = parseValueAt(source, afterName) ?: return null
            map[(name as NameObj).value] = value
            p = afterValue
        }
    }

    private fun parseArray(source: ByteArray, start: Int): Pair<Obj, Int>? {
        var p = start + 1
        val items = ArrayList<Obj>()
        while (true) {
            while (p < source.size && isWhitespace(source[p])) p++
            if (p >= source.size) return null
            if (source[p] == ']'.code.toByte()) return ArrObj(items) to (p + 1)
            val (value, next) = parseValueAt(source, p) ?: return null
            items += value
            p = next
            if (items.size > 100_000) return null
        }
    }

    private fun parseName(source: ByteArray, start: Int): Pair<Obj, Int>? {
        var p = start + 1
        val sb = StringBuilder()
        while (p < source.size) {
            val c = source[p].toInt() and 0xFF
            if (isWhitespace(source[p]) || c.toChar() in "/[]<>(){}%") break
            if (c == '#'.code && p + 2 < source.size) {
                val hex = String(source, p + 1, 2, Charsets.ISO_8859_1).toIntOrNull(16)
                if (hex != null) {
                    sb.append(hex.toChar())
                    p += 3
                    continue
                }
            }
            sb.append(c.toChar())
            p++
        }
        return NameObj(sb.toString()) to p
    }

    private fun parseLiteralString(source: ByteArray, start: Int): Pair<Obj, Int>? {
        var p = start + 1
        var depth = 1
        val out = ByteArrayOutputStream()
        while (p < source.size) {
            val c = source[p].toInt() and 0xFF
            when {
                c == '\\'.code -> {
                    p++
                    if (p >= source.size) break
                    when (val esc = (source[p].toInt() and 0xFF).toChar()) {
                        'n' -> { out.write('\n'.code); p++ }
                        'r' -> { out.write('\r'.code); p++ }
                        't' -> { out.write('\t'.code); p++ }
                        'b' -> { out.write(8); p++ }
                        'f' -> { out.write(12); p++ }
                        '(', ')', '\\' -> { out.write(esc.code); p++ }
                        '\r' -> { p++; if (p < source.size && source[p] == '\n'.code.toByte()) p++ }
                        '\n' -> { p++ }
                        in '0'..'7' -> {
                            var value = 0
                            var digits = 0
                            while (p < source.size && digits < 3 && (source[p].toInt() and 0xFF).toChar() in '0'..'7') {
                                value = value * 8 + ((source[p].toInt() and 0xFF) - '0'.code)
                                p++
                                digits++
                            }
                            out.write(value and 0xFF)
                        }
                        else -> { out.write(esc.code); p++ }
                    }
                }
                c == '('.code -> { depth++; out.write(c); p++ }
                c == ')'.code -> {
                    depth--
                    p++
                    if (depth == 0) return StrObj(out.toByteArray()) to p
                    out.write(c)
                }
                else -> { out.write(c); p++ }
            }
        }
        return StrObj(out.toByteArray()) to p
    }

    private fun parseHexString(source: ByteArray, start: Int): Pair<Obj, Int>? {
        var p = start + 1
        val digits = StringBuilder()
        while (p < source.size && source[p] != '>'.code.toByte()) {
            val c = (source[p].toInt() and 0xFF).toChar()
            if (c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F') digits.append(c)
            p++
        }
        if (p >= source.size) return null
        if (digits.length % 2 == 1) digits.append('0')
        val bytes = ByteArray(digits.length / 2)
        for (i in bytes.indices) {
            bytes[i] = digits.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return StrObj(bytes) to (p + 1)
    }

    private fun parseNumberOrRef(source: ByteArray, start: Int): Pair<Obj, Int>? {
        val (value, next) = readIntLoose(source, start)
            ?: return readReal(source, start)?.let { NumObj(it.first) to it.second }
        // Could be "12 0 R" — an indirect reference.
        val afterFirst = skipWhitespaceIn(source, next)
        val second = readIntLoose(source, afterFirst)
        if (second != null) {
            val afterSecond = skipWhitespaceIn(source, second.second)
            if (afterSecond < source.size && source[afterSecond] == 'R'.code.toByte()) {
                val boundary = afterSecond + 1 >= source.size ||
                    isWhitespace(source[afterSecond + 1]) ||
                    source[afterSecond + 1].toInt().toChar() in "/[]<>()"
                if (boundary) return RefObj(value, second.first) to (afterSecond + 1)
            }
        }
        val real = readReal(source, start)
        return if (real != null && real.second > next) NumObj(real.first) to real.second else NumObj(value.toDouble()) to next
    }

    private fun readReal(source: ByteArray, start: Int): Pair<Double, Int>? {
        var p = start
        if (p < source.size && (source[p] == '-'.code.toByte() || source[p] == '+'.code.toByte())) p++
        var seenDot = false
        val sb = StringBuilder()
        while (p < source.size) {
            val c = (source[p].toInt() and 0xFF).toChar()
            if (c.isDigit()) { sb.append(c); p++; continue }
            if (c == '.' && !seenDot) { seenDot = true; sb.append(c); p++; continue }
            break
        }
        val value = sb.toString().toDoubleOrNull() ?: return null
        if (start < source.size && (source[start] == '-'.code.toByte())) return -value to p
        return value to p
    }

    private fun parseKeyword(source: ByteArray, start: Int): Pair<Obj, Int>? = when {
        matches(source, start, "true") -> BoolObj(true) to (start + 4)
        matches(source, start, "false") -> BoolObj(false) to (start + 5)
        matches(source, start, "null") -> NullObj to (start + 4)
        else -> null
    }

    // ---------------------------------------------------------------- streams

    private fun decodeStream(stream: StreamObj): ByteArray? {
        val filter = resolve(stream.dict.map["Filter"]) ?: return stream.raw
        val names = when (filter) {
            is NameObj -> listOf(filter.value)
            is ArrObj -> filter.items.mapNotNull { (it as? NameObj)?.value }
            else -> return null
        }
        if (names.isEmpty()) return stream.raw
        if (names.size > 1) return null
        val decoded = when (names[0]) {
            "FlateDecode", "Fl" -> inflate(stream.raw) ?: return null
            else -> return null
        }
        val params = resolve(stream.dict.map["DecodeParms"]) as? DictObj ?: return decoded
        return applyPredictor(params, decoded)
    }

    private fun applyPredictor(params: DictObj, input: ByteArray): ByteArray? {
        val predictor = (params.map["Predictor"] as? NumObj)?.value?.toInt() ?: 1
        if (predictor <= 1) return input
        if (predictor < 10) return null
        val colors = (params.map["Colors"] as? NumObj)?.value?.toInt() ?: 1
        val bits = (params.map["BitsPerComponent"] as? NumObj)?.value?.toInt() ?: 8
        val columns = (params.map["Columns"] as? NumObj)?.value?.toInt() ?: 1
        if (colors <= 0 || bits <= 0 || columns <= 0) return null

        val bytesPerPixel = maxOf(1, colors * bits / 8)
        val rowBytes = (columns * colors * bits + 7) / 8
        if (rowBytes <= 0) return null

        val out = ByteArrayOutputStream(input.size)
        var previous = IntArray(rowBytes)
        var p = 0
        while (p + 1 + rowBytes <= input.size) {
            val type = input[p].toInt() and 0xFF
            p++
            val row = IntArray(rowBytes) { input[p + it].toInt() and 0xFF }
            p += rowBytes
            when (type) {
                0 -> Unit
                1 -> for (i in bytesPerPixel until rowBytes) {
                    row[i] = (row[i] + row[i - bytesPerPixel]) and 0xFF
                }
                2 -> for (i in 0 until rowBytes) row[i] = (row[i] + previous[i]) and 0xFF
                3 -> for (i in 0 until rowBytes) {
                    val left = if (i >= bytesPerPixel) row[i - bytesPerPixel] else 0
                    row[i] = (row[i] + (left + previous[i]) / 2) and 0xFF
                }
                4 -> for (i in 0 until rowBytes) {
                    val a = if (i >= bytesPerPixel) row[i - bytesPerPixel] else 0
                    val b = previous[i]
                    val c = if (i >= bytesPerPixel) previous[i - bytesPerPixel] else 0
                    val pa = kotlin.math.abs(b - c)
                    val pb = kotlin.math.abs(a - c)
                    val pc = kotlin.math.abs(a + b - 2 * c)
                    val predictorValue = when {
                        pa <= pb && pa <= pc -> a
                        pb <= pc -> b
                        else -> c
                    }
                    row[i] = (row[i] + predictorValue) and 0xFF
                }
                else -> return null
            }
            row.forEach { out.write(it) }
            previous = row
        }
        return out.toByteArray()
    }

    private fun inflate(source: ByteArray): ByteArray? {
        if (source.isEmpty()) return null
        val inflater = Inflater()
        inflater.setInput(source)
        val out = ByteArrayOutputStream(source.size * 2)
        val buffer = ByteArray(16 * 1024)
        try {
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, read)
                }
                if (out.size() > 96 * 1024 * 1024) return null
            }
        } catch (_: Exception) {
            return null
        } finally {
            inflater.end()
        }
        return if (out.size() == 0) null else out.toByteArray()
    }

    // ---------------------------------------------------------------- outline

    private fun readSiblings(
        first: Obj,
        depth: Int,
        pages: Map<Int, Int>,
        visited: MutableSet<Int>,
        out: MutableList<OutlineEntry>,
    ) {
        if (depth > 14) return
        var current: Obj? = first
        var guard = 0
        while (current != null && guard++ < 20_000) {
            val ref = current
            if (ref is RefObj && !visited.add(ref.num)) return
            val dict = resolve(ref) as? DictObj ?: return

            val title = decodeText((dict.map["Title"] as? StrObj)?.bytes).trim()
            val flags = (dict.map["F"] as? NumObj)?.value?.toInt() ?: 0
            val page = pageForEntry(dict, pages)
            val children = mutableListOf<OutlineEntry>()
            dict.map["First"]?.let { readSiblings(it, depth + 1, pages, visited, children) }

            if (title.isNotEmpty()) {
                out += OutlineEntry(
                    title = title,
                    pageIndex = page,
                    bold = flags and 2 != 0,
                    italic = flags and 1 != 0,
                    children = children,
                )
            } else {
                out += children
            }
            current = dict.map["Next"]
        }
    }

    private fun pageForEntry(dict: DictObj, pages: Map<Int, Int>): Int? {
        val direct = dict.map["Dest"]?.let { pageFromDestination(it, pages) }
        if (direct != null) return direct
        val action = resolve(dict.map["A"]) as? DictObj ?: return null
        val subtype = (action.map["S"] as? NameObj)?.value
        if (subtype != null && subtype != "GoTo") return null
        return pageFromDestination(action.map["D"], pages)
    }

    private fun pageFromDestination(dest: Obj?, pages: Map<Int, Int>): Int? {
        val value = resolve(dest) ?: return null
        return when (value) {
            is ArrObj -> {
                when (val target = value.items.firstOrNull()) {
                    is RefObj -> pages[target.num]
                    is NumObj -> target.value.toInt().takeIf { it >= 0 }
                    else -> null
                }
            }
            is NameObj -> namedDestination(value.value, pages)
            is StrObj -> namedDestination(decodeText(value.bytes), pages)
            is DictObj -> value.map["D"]?.let { pageFromDestination(it, pages) }
            else -> null
        }
    }

    private fun namedDestination(name: String, pages: Map<Int, Int>): Int? {
        val catalog = catalog() ?: return null

        val names = resolve(catalog.map["Names"]) as? DictObj
        val dests = resolve(names?.map?.get("Dests")) as? DictObj
        val list = (dests?.map?.get("Names") as? ArrObj)?.items
        if (list != null) {
            var i = 0
            while (i + 1 < list.size) {
                val key = when (val k = resolve(list[i])) {
                    is StrObj -> decodeText(k.bytes)
                    is NameObj -> k.value
                    else -> null
                }
                if (key == name) return pageFromDestination(list[i + 1], pages)
                i += 2
            }
        }

        val legacy = resolve(catalog.map["Dests"]) as? DictObj
        legacy?.map?.get(name)?.let { return pageFromDestination(it, pages) }
        val trailerDests = resolve(trailer?.map?.get("Dests")) as? DictObj
        return trailerDests?.map?.get(name)?.let { pageFromDestination(it, pages) }
    }

    // ---------------------------------------------------------------- page tree

    private fun pageNumbers(): Map<Int, Int> {
        val catalog = catalog() ?: return emptyMap()
        val root = catalog.map["Pages"] as? RefObj ?: return emptyMap()
        val out = LinkedHashMap<Int, Int>()
        walkPages(root, out, 0, HashSet())
        return out
    }

    private fun walkPages(ref: RefObj, out: MutableMap<Int, Int>, depth: Int, visited: MutableSet<Int>) {
        if (depth > 40 || !visited.add(ref.num)) return
        val node = resolve(ref) as? DictObj ?: return
        val kids = resolve(node.map["Kids"]) as? ArrObj
        if (kids == null) {
            out[ref.num] = out.size
            return
        }
        val type = (node.map["Type"] as? NameObj)?.value
        if (type == "Page") {
            out[ref.num] = out.size
            return
        }
        kids.items.forEach { kid ->
            if (kid is RefObj) walkPages(kid, out, depth + 1, visited)
        }
    }

    // ---------------------------------------------------------------- text

    private fun decodeText(bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return ""
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE).trim('\u0000', ' ')
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8).trim('\u0000', ' ')
        }
        // Many producers write raw UTF-8 without a BOM. Anything that is not valid UTF-8 falls
        // back to Latin-1, which is what PDFDocEncoding is closest to.
        val utf8 = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
        val decoded = if (utf8 != null && !utf8.contains('\uFFFD')) utf8 else String(bytes, Charsets.ISO_8859_1)
        return decoded.trim('\u0000', ' ')
    }

    // ---------------------------------------------------------------- byte helpers

    private fun matches(at: Int, keyword: String): Boolean {
        if (at < 0 || at + keyword.length > data.size) return false
        for (i in keyword.indices) {
            if (data[at + i] != keyword[i].code.toByte()) return false
        }
        return true
    }

    private fun matches(source: ByteArray, at: Int, keyword: String): Boolean {
        if (at < 0 || at + keyword.length > source.size) return false
        for (i in keyword.indices) {
            if (source[at + i] != keyword[i].code.toByte()) return false
        }
        return true
    }

    private fun skipWsAt(from: Int): Int {
        var p = from
        while (p < data.size && isWhitespace(data[p])) p++
        return p
    }

    private fun skipWhitespaceIn(source: ByteArray, from: Int): Int {
        var p = from
        while (p < source.size && isWhitespace(source[p])) p++
        return p
    }

    private fun indexOf(keyword: String, from: Int): Int {
        val first = keyword[0].code.toByte()
        var i = maxOf(0, from)
        while (i <= data.size - keyword.length) {
            if (data[i] == first && matches(i, keyword)) return i
            i++
        }
        return -1
    }

    private fun readField(source: ByteArray, at: Int, width: Int): Long {
        var value = 0L
        for (i in 0 until width) {
            value = (value shl 8) or (source[at + i].toLong() and 0xFF)
        }
        return value
    }

    private fun readIntLoose(source: ByteArray, from: Int): Pair<Int, Int>? {
        var p = from
        while (p < source.size && isWhitespace(source[p])) p++
        var sign = 1
        if (p < source.size && (source[p] == '+'.code.toByte() || source[p] == '-'.code.toByte())) {
            if (source[p] == '-'.code.toByte()) sign = -1
            p++
        }
        var value = 0L
        var digits = 0
        while (p < source.size) {
            val c = source[p].toInt() and 0xFF
            if (c !in 0x30..0x39) break
            value = value * 10 + (c - 0x30)
            if (value > Int.MAX_VALUE) return null
            p++
            digits++
        }
        if (digits == 0) return null
        return (value.toInt() * sign) to p
    }

    private fun isWhitespace(b: Byte): Boolean {
        val v = b.toInt() and 0xFF
        return v == 0x20 || v == 0x0A || v == 0x0D || v == 0x09 || v == 0x0C || v == 0x00
    }
}
