package com.pdfshelf.data

/**
 * Sorting lives in SQL. An in-memory sort would need the whole table in the JVM and
 * would re-sort on every keystroke of the search field.
 */
enum class SortKey(val label: String, val orderBy: String) {
    DATE_MODIFIED("Date modified", "dateModified DESC, displayName COLLATE NOCASE ASC"),
    NAME("Name", "displayName COLLATE NOCASE ASC"),
    SIZE("Size", "sizeBytes DESC, displayName COLLATE NOCASE ASC"),
    DATE_ADDED("Date added", "dateAdded DESC, displayName COLLATE NOCASE ASC"),
    PAGES("Pages", "pageCount IS NULL, pageCount DESC, displayName COLLATE NOCASE ASC"),
    LAST_OPENED("Recently opened", "lastOpenedAt IS NULL, lastOpenedAt DESC, displayName COLLATE NOCASE ASC"),
}

enum class ViewMode { GRID, LIST }
