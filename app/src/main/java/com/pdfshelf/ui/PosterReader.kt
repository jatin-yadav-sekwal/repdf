package com.pdfshelf.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Page geometry of a document, read straight from the file with [PdfRenderer].
 *
 * Sizes are PDF points (72 per inch), which is also `androidx.pdf`'s "1x" zoom.
 */
internal data class PageMetrics(
    val pageCount: Int,
    val widthPt: Int,
    val heightPt: Int,
)

/**
 * The smallest zoom `androidx.pdf` will let a pinch reach. Anything that has to be scaled
 * further down than this to be seen whole cannot be shown by the stock viewer.
 */
internal const val STOCK_MIN_ZOOM = 0.5f

internal fun readPageMetrics(context: Context, uri: Uri): PageMetrics? {
    val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
    return descriptor.use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount <= 0) return@use null
            renderer.openPage(0).use { page ->
                PageMetrics(renderer.pageCount, page.width, page.height)
            }
        }
    }
}

/**
 * True when the stock viewer physically cannot fit the page on screen: it opens at fit-width
 * and clamps everything to 0.5x, so a 2 m wide banner would be cropped with no way back.
 *
 * Only single-page documents take this path — a page set is read like any other PDF.
 */
internal fun needsPosterReader(metrics: PageMetrics, viewport: IntSize): Boolean {
    if (metrics.pageCount != 1) return false
    if (metrics.widthPt <= 0 || metrics.heightPt <= 0) return false
    if (viewport.width <= 0 || viewport.height <= 0) return false
    val fitWidth = viewport.width / metrics.widthPt.toFloat()
    val fitPage = min(fitWidth, viewport.height / metrics.heightPt.toFloat())
    return fitPage < STOCK_MIN_ZOOM
}

/**
 * Whole-page viewer for banners, posters and plans.
 *
 * The page is rendered once with [PdfRenderer] at a resolution that stays sharp while
 * zooming, then shown fitted to the screen. Pinch zooms between the fitted view and 5x, drag
 * pans, double tap jumps between the two, and a single tap toggles the chrome.
 */
@Composable
internal fun PosterReader(
    uri: Uri,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var page by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(uri) {
        val rendered = withContext(Dispatchers.IO) {
            runCatching { renderFirstPage(context, uri) }.getOrNull()
        }
        failed = rendered == null
        page = rendered?.asImageBitmap()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        val image = page
        when {
            image != null -> ZoomablePage(image = image, onTap = onTap)

            failed -> Text(
                text = "This page is too large to open.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp),
            )

            else -> CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun ZoomablePage(image: ImageBitmap, onTap: () -> Unit) {
    var box by remember { mutableStateOf(IntSize.Zero) }
    val zoom = remember(image) { ZoomState() }

    Image(
        bitmap = image,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size ->
                box = size
                // A rotation may leave the pan offset outside the new bounds.
                zoom.offset = zoom.limit(zoom.offset, zoom.scale, image, size)
            }
            .graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            }
            .pointerInput(image) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val next = (zoom.scale * zoomChange).coerceIn(1f, MAX_POSTER_ZOOM)
                    val factor = next / zoom.scale
                    val focus = centroid - Offset(size.width / 2f, size.height / 2f)
                    val shifted = focus + pan - (focus - zoom.offset) * factor
                    zoom.scale = next
                    zoom.offset = zoom.limit(shifted, next, image, box)
                }
            }
            .pointerInput(image) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (zoom.scale > 1.05f) {
                            zoom.scale = 1f
                            zoom.offset = Offset.Zero
                        } else {
                            val focus = tap - Offset(size.width / 2f, size.height / 2f)
                            zoom.scale = MAX_POSTER_ZOOM / 2f
                            zoom.offset = zoom.limit(
                                offset = focus * (1f - zoom.scale),
                                scale = zoom.scale,
                                image = image,
                                box = box,
                            )
                        }
                    },
                )
            },
    )
}

private class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)

    /** Keeps the page from being dragged off screen at the current [scale]. */
    fun limit(offset: Offset, scale: Float, image: ImageBitmap, box: IntSize): Offset {
        if (box.width <= 0 || box.height <= 0) return offset
        val fitted = fitInside(image.width.toFloat(), image.height.toFloat(), box)
        val slackX = ((fitted.x * scale - box.width) / 2f).coerceAtLeast(0f)
        val slackY = ((fitted.y * scale - box.height) / 2f).coerceAtLeast(0f)
        return Offset(
            offset.x.coerceIn(-slackX, slackX),
            offset.y.coerceIn(-slackY, slackY),
        )
    }
}

/** Size the image takes inside [box] under [ContentScale.Fit]. */
private fun fitInside(width: Float, height: Float, box: IntSize): Offset {
    if (width <= 0f || height <= 0f || box.width <= 0 || box.height <= 0) {
        return Offset(width, height)
    }
    val factor = min(box.width / width, box.height / height)
    return Offset(width * factor, height * factor)
}

/**
 * Renders page one at the best resolution the bitmap budget allows. A banner several metres
 * wide lands around 2600 px, an A1 poster closer to 6 megapixels.
 */
private fun renderFirstPage(context: Context, uri: Uri): Bitmap? {
    val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
    return descriptor.use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount <= 0) return@use null
            renderer.openPage(0).use { page ->
                if (page.width <= 0 || page.height <= 0) return@use null
                val pixels = page.width.toFloat() * page.height
                val scale = min(
                    MAX_POSTER_EDGE_PX.toFloat() / max(page.width, page.height),
                    sqrt(MAX_POSTER_PIXELS / pixels),
                )
                val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                // PDF pages are transparent; posters are printed on white stock.
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }
}

private const val MAX_POSTER_ZOOM = 5f
private const val MAX_POSTER_EDGE_PX = 2600
private const val MAX_POSTER_PIXELS = 6_000_000f
