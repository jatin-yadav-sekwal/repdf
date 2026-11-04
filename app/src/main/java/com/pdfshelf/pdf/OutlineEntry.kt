package com.pdfshelf.pdf

/**
 * One row of a PDF's table of contents — what viewers call the document outline or bookmarks.
 *
 * @param pageIndex 0-based page the entry points at, or null when the destination is broken or
 *   uses a name this reader could not resolve. Such entries are still listed (they carry the
 *   chapter structure) but are not tappable.
 */
data class OutlineEntry(
    val title: String,
    val pageIndex: Int?,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val children: List<OutlineEntry> = emptyList(),
)

/** Flattens the tree for the "current chapter" lookup. */
fun List<OutlineEntry>.flatten(): List<OutlineEntry> = buildList {
    fun walk(entries: List<OutlineEntry>) {
        entries.forEach { entry ->
            add(entry)
            walk(entry.children)
        }
    }
    walk(this@flatten)
}
