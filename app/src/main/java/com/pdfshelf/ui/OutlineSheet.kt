package com.pdfshelf.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pdfshelf.R
import com.pdfshelf.pdf.OutlineEntry

private data class OutlineRow(
    val entry: OutlineEntry,
    val depth: Int,
    val key: String,
    val hasChildren: Boolean,
)

/**
 * The document's table of contents, as a sheet.
 *
 * A sheet rather than a drawer on purpose: the page itself is a horizontally pannable view, and
 * an edge-swipe drawer would steal drags that belong to the document. Parents expand in place,
 * so a deep book stays navigable without leaving the panel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutlineSheet(
    entries: List<OutlineEntry>,
    currentPage: () -> Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val page = currentPage()

    // Land on the branch the reader is already in: with 40 chapters, a fully collapsed list
    // is a scavenger hunt. Seeding runs once per document, so collapsing a section afterwards
    // stays collapsed while scrolling.
    LaunchedEffect(entries) {
        if (entries.isEmpty()) return@LaunchedEffect
        pathToPage(entries, currentPage()).forEach { expanded[it] = true }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(Modifier.fillMaxHeight(0.78f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Contents", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${entries.size} top-level sections",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close contents",
                    )
                }
            }
            HorizontalDivider()

            val rows = buildList {
                fun walk(list: List<OutlineEntry>, depth: Int, prefix: String) {
                    list.forEachIndexed { index, entry ->
                        val key = if (prefix.isEmpty()) "$index" else "$prefix/$index"
                        add(OutlineRow(entry, depth, key, entry.children.isNotEmpty()))
                        if (expanded[key] == true) walk(entry.children, depth + 1, key)
                    }
                }
                walk(entries, 0, "")
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(rows, key = { it.key }) { row ->
                    val open = expanded[row.key] == true
                    val target = row.entry.pageIndex
                    val current = target != null && target == page

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clickable {
                                if (row.hasChildren && (target == null || open)) {
                                    expanded[row.key] = !open
                                } else if (target != null) {
                                    onSelect(target)
                                } else if (row.hasChildren) {
                                    expanded[row.key] = true
                                }
                            }
                            .padding(start = 12.dp + (row.depth * 16).dp, end = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                            if (row.hasChildren) {
                                IconButton(
                                    onClick = { expanded[row.key] = !open },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_expand_more),
                                        contentDescription = if (open) "Collapse" else "Expand",
                                        modifier = Modifier
                                            .size(20.dp)
                                            .rotate(if (open) 0f else -90f),
                                    )
                                }
                            }
                        }
                        Text(
                            text = row.entry.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = if (row.depth == 0) 15.sp else 14.sp,
                                fontWeight = when {
                                    row.entry.bold -> FontWeight.SemiBold
                                    row.depth == 0 -> FontWeight.Medium
                                    else -> FontWeight.Normal
                                },
                            ),
                            color = if (current) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp),
                        )
                        if (target != null) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "${target + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (current) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Keys of the entries leading to the section that contains [page], outermost first. */
private fun pathToPage(entries: List<OutlineEntry>, page: Int): List<String> {
    var best = emptyList<String>()

    fun walk(list: List<OutlineEntry>, depth: Int, prefix: String, trail: List<String>) {
        list.forEachIndexed { index, entry ->
            val key = if (prefix.isEmpty()) "$index" else "$prefix/$index"
            val path = trail + key
            val target = entry.pageIndex
            if (target != null && target <= page) {
                best = path
            }
            if (entry.children.isNotEmpty()) walk(entry.children, depth + 1, key, path)
        }
    }

    walk(entries, 0, "", emptyList())
    // Drop the leaf: opening its parents is what makes it visible.
    return if (best.size > 1) best.dropLast(1) else emptyList()
}
