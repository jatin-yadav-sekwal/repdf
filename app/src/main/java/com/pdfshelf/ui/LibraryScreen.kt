package com.pdfshelf.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pdfshelf.R
import com.pdfshelf.data.PdfEntity
import com.pdfshelf.data.SortKey
import com.pdfshelf.data.ViewMode
import com.pdfshelf.ui.components.InfoPanel
import com.pdfshelf.ui.components.PdfGridCard
import com.pdfshelf.ui.components.PdfListRow
import com.pdfshelf.ui.components.RepdfScrollbar
import com.pdfshelf.ui.components.listProgress
import com.pdfshelf.ui.components.scrubIndex
import com.pdfshelf.util.formatCount
import com.pdfshelf.util.shareDocuments
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpen: (PdfEntity) -> Unit,
    onRequestAccess: () -> Unit,
    onOpenDocument: () -> Unit,
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val accessGranted by viewModel.accessGranted.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val folder by viewModel.folderFilter.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()

    var searchActive by rememberSaveable { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingDelete by remember { mutableStateOf(false) }
    var pendingFolderRemoval by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    // The scrollbar needs a continuous 0..1 position and a thumb size, both of which Compose
    // lazily hands out as item indices plus an offset into the first visible item.
    val gridScroll by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            val itemHeight = if (first == null) 0f else first.size.height.toFloat()
            val into = if (first != null && itemHeight > 0f) {
                (-first.offset.y).toFloat().coerceIn(0f, itemHeight)
            } else {
                0f
            }
            listProgress(gridState.firstVisibleItemIndex, into, itemHeight, info.totalItemsCount)
        }
    }
    val gridThumb by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            if (info.totalItemsCount <= 0) 1f
            else info.visibleItemsInfo.size.toFloat() / info.totalItemsCount
        }
    }
    val listScroll by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            val itemHeight = if (first == null) 0f else first.size.toFloat()
            listProgress(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset.toFloat(),
                itemHeight,
                info.totalItemsCount,
            )
        }
    }
    val listThumb by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.totalItemsCount <= 0) 1f
            else info.visibleItemsInfo.size.toFloat() / info.totalItemsCount
        }
    }

    val gridMode = settings.viewMode == ViewMode.GRID
    val scrolledDown = if (gridMode) gridScroll > 0.01f else listScroll > 0.01f

    LaunchedEffect(notice) {
        val message = notice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissNotice()
    }
    LaunchedEffect(searchActive) {
        if (searchActive) focusRequester.requestFocus()
    }

    if (selected.isNotEmpty()) {
        BackHandler { selected = emptySet() }
    }

    fun toggle(uri: String) {
        selected = if (uri in selected) selected - uri else selected + uri
    }

    fun onItemClick(item: PdfEntity) {
        if (selected.isEmpty()) onOpen(item) else toggle(item.uri)
    }

    // Selecting is the long-press gesture; the star moved into the selection bar, where a
    // multi-select can be favourited in one go.
    fun onItemLongClick(item: PdfEntity) = toggle(item.uri)

    val selectedRows = items.filter { it.uri in selected }
    val allFavourite = selectedRows.isNotEmpty() && selectedRows.all { it.isFavorite }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            AnimatedVisibility(
                visible = scrolledDown && items.isNotEmpty() && selected.isEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            if (gridMode) gridState.animateScrollToItem(0)
                            else listState.animateScrollToItem(0)
                        }
                    },
                    modifier = Modifier.padding(end = 10.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_up),
                        contentDescription = "Back to top",
                    )
                }
            }
        },
        topBar = {
            Column {
                if (selected.isEmpty()) {
                    TopAppBar(
                        title = {
                            Text("PDFs", style = MaterialTheme.typography.titleLarge)
                        },
                        actions = {
                            FilledTonalIconButton(onClick = onOpenDocument) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_file_open),
                                    contentDescription = "Open PDF",
                                )
                            }
                            FilledTonalIconButton(onClick = {
                                searchActive = !searchActive
                                if (!searchActive) viewModel.clearSearch()
                            }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = "Search",
                                )
                            }
                            FilledTonalIconButton(onClick = {
                                viewModel.setViewMode(
                                    if (settings.viewMode == ViewMode.GRID) ViewMode.LIST
                                    else ViewMode.GRID,
                                )
                            }) {
                                Icon(
                                    painter = painterResource(
                                        if (settings.viewMode == ViewMode.GRID) R.drawable.ic_list
                                        else R.drawable.ic_grid,
                                    ),
                                    contentDescription = "Switch layout",
                                )
                            }
                            Box {
                                FilledTonalIconButton(onClick = { sortMenuOpen = true }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_sort),
                                        contentDescription = "Sort",
                                    )
                                }
                                SortMenu(
                                    expanded = sortMenuOpen,
                                    current = settings.sortKey,
                                    onDismiss = { sortMenuOpen = false },
                                    onPick = { key ->
                                        viewModel.setSortKey(key)
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        },
                    )
                } else {
                    SelectionTopBar(
                        count = selected.size,
                        allFavourite = allFavourite,
                        onClose = { selected = emptySet() },
                        onFavourite = {
                            viewModel.setFavorite(selected, !allFavourite)
                            selected = emptySet()
                        },
                        onShare = {
                            shareDocuments(context, selected.map { Uri.parse(it) })
                            selected = emptySet()
                        },
                        onDelete = { pendingDelete = true },
                    )
                }

                AnimatedVisibility(visible = searchActive && selected.isEmpty()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = viewModel::onSearchChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .focusRequester(focusRequester),
                        placeholder = { Text("Search PDFs") },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.clearSearch() }) {
                                    Text("Clear", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                    )
                }

                AnimatedVisibility(visible = query.isNotBlank() && selected.isEmpty()) {
                    Text(
                        text = "Search results for \"$query\"",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                    )
                }

                if (selected.isEmpty() && folders.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FolderChip(
                                label = "All",
                                selected = folder == null,
                                onClick = { viewModel.setFolderFilter(null) },
                            )
                        }
                        items(folders) { name ->
                            FolderChip(
                                label = name,
                                selected = folder == name,
                                onClick = { viewModel.setFolderFilter(name) },
                                // Removing is only offered once the folder is picked, so an
                                // accidental tap on an unselected chip cannot revoke anything.
                                onRemove = if (folder == name) {
                                    { pendingFolderRemoval = name }
                                } else {
                                    null
                                },
                            )
                        }
                        item {
                            FolderChip(
                                label = "+ Add folder",
                                selected = false,
                                onClick = onRequestAccess,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                ),
        ) {
            when {
                !accessGranted && items.isEmpty() -> InfoPanel(
                    title = "Add a folder",
                    body = "Choose a folder with your documents — Documents, or a folder inside Download. Android does not allow picking Download itself.",
                    actionLabel = "Choose folder",
                    onAction = onRequestAccess,
                    secondaryActionLabel = "Open a PDF directly",
                    onSecondaryAction = onOpenDocument,
                    modifier = Modifier.align(Alignment.Center),
                )

                items.isEmpty() && query.isNotBlank() -> InfoPanel(
                    title = "No matches",
                    body = "Nothing on this device matched \"$query\".",
                    actionLabel = "Clear search",
                    onAction = viewModel::clearSearch,
                    modifier = Modifier.align(Alignment.Center),
                )

                items.isEmpty() && folder != null -> InfoPanel(
                    title = "Nothing in $folder",
                    body = "No PDFs in this folder yet. Files added there show up on their own.",
                    actionLabel = "Show all",
                    onAction = { viewModel.setFolderFilter(null) },
                    modifier = Modifier.align(Alignment.Center),
                )

                items.isEmpty() -> InfoPanel(
                    title = if (syncing) "Looking for PDFs…" else "No PDFs in this folder",
                    body = if (syncing) {
                        "Reading the folders you chose."
                    } else {
                        "Nothing here yet. Add another folder, or open a single PDF."
                    },
                    actionLabel = if (syncing) null else "Add folder",
                    onAction = if (syncing) null else onRequestAccess,
                    secondaryActionLabel = if (syncing) null else "Open a PDF",
                    onSecondaryAction = if (syncing) null else onOpenDocument,
                    busy = syncing,
                    modifier = Modifier.align(Alignment.Center),
                )

                settings.viewMode == ViewMode.GRID -> PullToRefreshBox(
                    isRefreshing = syncing,
                    onRefresh = { viewModel.refresh(force = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 132.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 4.dp,
                                bottom = 28.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(items, key = { it.uri }) { item ->
                                PdfGridCard(
                                    item = item,
                                    selected = item.uri in selected,
                                    onClick = { onItemClick(item) },
                                    onLongClick = { onItemLongClick(item) },
                                    requestThumbnail = { viewModel.requestThumbnail(item) },
                                )
                            }
                        }
                        RepdfScrollbar(
                            progress = gridScroll,
                            thumbFraction = gridThumb,
                            onScrub = { fraction ->
                                scope.launch { gridState.scrollToItem(scrubIndex(fraction, items.size)) }
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(18.dp),
                        )
                    }
                }

                else -> PullToRefreshBox(
                    isRefreshing = syncing,
                    onRefresh = { viewModel.refresh(force = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                        ) {
                            items(items, key = { it.uri }) { item ->
                                PdfListRow(
                                    item = item,
                                    selected = item.uri in selected,
                                    onClick = { onItemClick(item) },
                                    onLongClick = { onItemLongClick(item) },
                                    requestThumbnail = { viewModel.requestThumbnail(item) },
                                )
                            }
                        }
                        RepdfScrollbar(
                            progress = listScroll,
                            thumbFraction = listThumb,
                            onScrub = { fraction ->
                                scope.launch { listState.scrollToItem(scrubIndex(fraction, items.size)) }
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(18.dp),
                        )
                    }
                }
            }
        }
    }

    pendingFolderRemoval?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingFolderRemoval = null },
            title = { Text("Remove \"$name\"?") },
            text = {
                Text(
                    "Its PDFs stay on your device. They just stop appearing in this app " +
                        "until you add the folder again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeFolder(name)
                        pendingFolderRemoval = null
                    },
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingFolderRemoval = null }) { Text("Cancel") }
            },
        )
    }

    if (pendingDelete) {
        AlertDialog(
            onDismissRequest = { pendingDelete = false },
            title = { Text("Delete ${formatCount(selected.size, "document")}?") },
            text = {
                Text(
                    "The files are removed from this device, not just from the shelf. " +
                        "This cannot be undone.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(selected)
                        selected = emptySet()
                        pendingDelete = false
                    },
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    allFavourite: Boolean,
    onClose: () -> Unit,
    onFavourite: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "Clear selection",
                )
            }
        },
        title = { Text(formatCount(count, "selected"), style = MaterialTheme.typography.titleMedium) },
        actions = {
            IconButton(onClick = onFavourite) {
                Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = if (allFavourite) "Remove favourite" else "Favourite",
                    tint = if (allFavourite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
            }
            IconButton(onClick = onShare) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = "Share",
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = "Delete",
                )
            }
        },
    )
}

@Composable
private fun SortMenu(
    expanded: Boolean,
    current: SortKey,
    onDismiss: () -> Unit,
    onPick: (SortKey) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text(
            text = "Sort by",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        SortKey.entries.forEach { key ->
            DropdownMenuItem(
                text = { Text(key.label) },
                onClick = { onPick(key) },
                trailingIcon = {
                    if (key == current) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        trailingIcon = onRemove?.let { remove ->
            {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = remove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Remove $label folder",
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        },
        shape = MaterialTheme.shapes.small,
    )
}
