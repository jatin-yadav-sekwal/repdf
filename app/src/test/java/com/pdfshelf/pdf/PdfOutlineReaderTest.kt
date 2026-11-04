package com.pdfshelf.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfOutlineReaderTest {

    private fun readFixture(name: String): List<OutlineEntry> {
        val bytes = checkNotNull(javaClass.getResourceAsStream("/pdf/$name")) {
            "missing fixture $name"
        }.use { it.readBytes() }
        return PdfOutlineReader.read(bytes)
    }

    @Test
    fun `reads a flat outline from a classic xref table`() {
        val entries = readFixture("toc-flat.pdf")

        assertEquals(
            listOf("Introduction", "Getting Started", "Configuration", "Appendix A: Flags"),
            entries.map { it.title },
        )
        assertEquals(listOf(0, 1, 4, 10), entries.map { it.pageIndex })
        assertTrue(entries.all { it.children.isEmpty() })
    }

    @Test
    fun `keeps nesting and page targets from a nested outline`() {
        val entries = readFixture("toc-nested.pdf")

        assertEquals(4, entries.size)
        assertEquals(listOf("1 Introduction", "2 Data", "3 Classification", "4 What You Get"), entries.map { it.title })
        assertEquals(listOf(0, 3, 7, 11), entries.map { it.pageIndex })

        val intro = entries[0]
        assertEquals(listOf("1.1 Scope", "1.2 Conventions"), intro.children.map { it.title })
        assertEquals(listOf(1, 2), intro.children.map { it.pageIndex })

        val data = entries[1]
        assertEquals(listOf("2.1 Sources"), data.children.map { it.title })
        assertEquals(
            listOf("2.1.1 Files", "2.1.2 Streams"),
            data.children.single().children.map { it.title },
        )
        assertEquals(listOf(5, 6), data.children.single().children.map { it.pageIndex })
    }

    @Test
    fun `returns nothing when the document has no outline`() {
        assertTrue(readFixture("toc-none.pdf").isEmpty())
    }

    @Test
    fun `reads an outline stored in a compressed object stream behind an xref stream`() {
        val entries = readFixture("toc-xrefstream.pdf")

        assertEquals(listOf("Chapter One", "Chapter Two"), entries.map { it.title })
        assertEquals(listOf(0, 1), entries.map { it.pageIndex })
    }

    @Test
    fun `garbage input is not fatal`() {
        assertTrue(PdfOutlineReader.read(ByteArray(0)).isEmpty())
        assertTrue(PdfOutlineReader.read("%PDF-1.7 not really".toByteArray()).isEmpty())
        assertTrue(PdfOutlineReader.read(ByteArray(4096) { 0x5A }).isEmpty())
    }

    @Test
    fun `broken offsets still yield the outline`() {
        val bytes = checkNotNull(javaClass.getResourceAsStream("/pdf/toc-flat.pdf")).use { it.readBytes() }
        // Corrupt every cross-reference offset: a reader that trusts the table sees nothing,
        // the scan-based fallback should still find the catalog and the outline.
        val corrupted = String(bytes, Charsets.ISO_8859_1)
            .replace(Regex("(?m)^(\\d{10}) (\\d{5}) n\\r?$")) { "0000000000 00000 n" }
            .toByteArray(Charsets.ISO_8859_1)

        val entries = PdfOutlineReader.read(corrupted)
        assertEquals(4, entries.size)
        assertEquals("Introduction", entries.first().title)
        assertEquals(0, entries.first().pageIndex)
    }

    @Test
    fun `decodes non-ascii titles`() {
        val entries = readFixture("toc-unicode.pdf")

        assertEquals(listOf("Préface", "Überblick — Grundlagen", "日本語の章"), entries.map { it.title })
    }
}
