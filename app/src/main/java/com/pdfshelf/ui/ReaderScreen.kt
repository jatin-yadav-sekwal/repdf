package com.pdfshelf.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.pdf.ExperimentalPdfApi
import androidx.pdf.PdfDocument
import androidx.pdf.PdfPasswordException
import androidx.pdf.SandboxedPdfLoader
import androidx.pdf.compose.PdfViewer
import androidx.pdf.compose.rememberPdfViewerState
import com.pdfshelf.Graph
import com.pdfshelf.R
import com.pdfshelf.pdf.OutlineEntry
import com.pdfshelf.pdf.OutlineRepository
import com.pdfshelf.util.shareDocuments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reader.
 *
 * `androidx.pdf` renders through a sandboxed pdfium service: continuous scrolling with a fast
 * scroller, pinch zoom, text selection, in-document search, password prompts and form widgets
 * all come for free. We only supply the chrome, which hides on tap so the page can use the
 * whole screen.
 *
 * The fast scroller is the library's own — restyled through drawable/dimen overrides in
 * `res/drawable/fast_scroll_thumb_drawable.xml` and `res/values/dimens.xml` — so the page badge
 * appears only while scrolling, the way it does in Drive.
 */
@OptIn(ExperimentalPdfApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    documentUri: Uri,
    title: String,
    onBack: () -> Unit,
    onHome: () -> Unit = {},
) {
    val context = LocalContext.current
    val loader = remember(context) { SandboxedPdfLoader(context) }
    val viewerState = rememberPdfViewerState()
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()

    var document by remember(documentUri) { mutableStateOf<PdfDocument?>(null) }
    var error by remember(documentUri) { mutableStateOf<String?>(null) }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var metrics by remember(documentUri) { mutableStateOf<PageMetrics?>(null) }
    var measured by remember(documentUri) { mutableStateOf(false) }
    var outline by remember(documentUri) { mutableStateOf<List<OutlineEntry>>(emptyList()) }
    var outlineOpen by rememberSaveable { mutableStateOf(false) }

    // Banners and posters are wider than the stock viewer can scale down, so they get their
    // own whole-page renderer. Everything else stays on androidx.pdf.
    val viewport = if (window.width > 0 && window.height > 0) {
        window
    } else {
        with(density) {
            IntSize(
                configuration.screenWidthDp.dp.roundToPx(),
                configuration.screenHeightDp.dp.roundToPx(),
            )
        }
    }
    val poster = metrics?.let { needsPosterReader(it, viewport) } == true

    LaunchedEffect(documentUri) {
        metrics = withContext(Dispatchers.IO) {
            runCatching { readPageMetrics(context, documentUri) }.getOrNull()
        }
        measured = true
        runCatching { Graph.repository.markOpened(documentUri.toString()) }
    }

    // The outline lives in the file, not in PdfDocument, so it is read separately. An empty
    // result simply means no contents button; a broken file is not worth an error banner.
    LaunchedEffect(documentUri) {
        outline = OutlineRepository.load(context, documentUri)
    }

    // Wait for the page size before opening: if it turns out to be a poster, loading it into
    // the pdfium service would only be wasted work.
    LaunchedEffect(documentUri, measured, poster) {
        if (!measured || poster) return@LaunchedEffect
        error = null
        runCatching { withContext(Dispatchers.IO) { loader.openDocument(documentUri) } }
            .onSuccess { document = it }
            .onFailure { throwable ->
                error = when (throwable) {
                    is PdfPasswordException -> "This PDF is password protected."
                    is SecurityException -> "This file can no longer be read. It may have been moved."
                    else -> throwable.message ?: "Could not open this PDF."
                }
            }
    }

    DisposableEffect(documentUri) {
        onDispose { runCatching { document?.close() } }
    }

    val current = document
    val failure = error
    val contents = outline
    val showContents = contents.isNotEmpty() && !poster && current != null

    // The page lives in its own inset card. The top edge is pinned below where the title bar
    // sits rather than following it, so hiding the bar never re-lays out (and never disturbs
    // the scroll position or zoom of) the document.
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val windowTop = statusTop + TopBarBand + 8.dp
    val windowBottom = navBottom + 14.dp
    val windowShape = RoundedCornerShape(16.dp)

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 8.dp, top = windowTop, bottom = windowBottom)
                .clip(windowShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    shape = windowShape,
                ),
        ) {
            when {
                failure != null -> ReaderMessage(failure)

                poster -> PosterReader(
                    uri = documentUri,
                    onTap = { chromeVisible = !chromeVisible },
                    modifier = Modifier.fillMaxSize(),
                )

                current == null -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Opening document…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> PdfViewer(
                    pdfDocument = current,
                    state = viewerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onTapToggle { chromeVisible = !chromeVisible },
                    contentPadding = PaddingValues(vertical = 12.dp),
                )
            }
        }

        // Contents floats over the page instead of living in the title bar, and stays put when
        // the bar fades out: it is the one control that is useful mid-reading.
        if (showContents) {
            ContentsButton(
                onClick = { outlineOpen = true },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = windowTop + 8.dp, start = 16.dp),
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onHome) {
                        Icon(
                            painter = painterResource(R.drawable.ic_home),
                            contentDescription = "Home",
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                    ShareButton(onClick = { shareDocuments(context, listOf(documentUri)) })
                    Spacer(Modifier.width(10.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        }
    }

    if (outlineOpen && showContents) {
        OutlineSheet(
            entries = contents,
            // Read lazily so page tracking during scrolling does not invalidate the whole
            // reader: only the open sheet recomposes.
            currentPage = { viewerState.firstVisiblePage },
            onDismiss = { outlineOpen = false },
            onSelect = { page ->
                // Scroll first, then dismiss: if the sheet disappears before the viewer gets
                // the call, the PdfView can be mid-teardown and the scroll silently no-ops.
                scope.launch {
                    android.util.Log.d("RePDF", "contents -> page $page")
                    val ok = runCatching { viewerState.scrollToPage(page) }.isSuccess
                    if (!ok) {
                        android.util.Log.w("RePDF", "scrollToPage failed; retrying")
                        kotlinx.coroutines.delay(200)
                        runCatching { viewerState.scrollToPage(page) }
                    }
                    kotlinx.coroutines.delay(80)
                    outlineOpen = false
                }
            },
        )
    }
}

/** Height the title bar occupies, so the page window can start below it whether it is shown or not. */
private val TopBarBand = 64.dp

/**
 * Share, as a labelled pill: the title bar's only action, so it earns the extra width.
 */
@Composable
private fun ShareButton(onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(start = 14.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_share),
            contentDescription = null,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(text = "Share", style = MaterialTheme.typography.labelLarge)
    }
}

/** Contents, floating in the page window's corner. */
@Composable
private fun ContentsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = 3.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_toc),
                contentDescription = "Contents",
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Watches taps without consuming the event, so links, text selection and form widgets inside
 * the page keep working while a plain tap toggles the chrome.
 */
private fun Modifier.onTapToggle(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var moved = false
        var released = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                moved = true
            }
            if (!change.pressed) {
                released = true
                break
            }
        }
        if (released && !moved) onTap()
    }
}

@Composable
private fun ReaderMessage(message: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Cannot display this file",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
