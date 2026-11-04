package com.pdfshelf.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * A slim scrollbar drawn over a scrolling list.
 *
 * Compose has no scrollbar of its own, and the shelf is the one screen where "how far down am I"
 * genuinely matters: a few hundred documents are easy to get lost in. The thumb stays visible
 * (dimmed) and can be dragged, which is what people expect from a system scrollbar.
 *
 * @param progress how far the list is scrolled, 0f at the top and 1f at the bottom.
 * @param thumbFraction visible fraction of the content, 0f..1f. At 1f the bar hides because
 *   everything already fits on screen.
 * @param onScrub called while dragging with the new 0f..1f position.
 */
@Composable
fun RepdfScrollbar(
    progress: Float,
    thumbFraction: Float,
    onScrub: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (thumbFraction >= 0.999f) return

    val density = LocalDensity.current
    var scrubbing by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (scrubbing) 0.85f else 0.38f, label = "scrollbarAlpha")
    val thumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val scrubCallback by rememberUpdatedState(onScrub)
    val progressState by rememberUpdatedState(progress.coerceIn(0f, 1f))
    val fractionState by rememberUpdatedState(thumbFraction.coerceIn(0f, 1f))
    val edgePadding = 4.dp
    val minThumb = 44.dp

    BoxWithConstraints(modifier) {
        val heightPx = with(density) { maxHeight.toPx() }
        if (heightPx <= 0f) return@BoxWithConstraints
        val padPx = with(density) { edgePadding.toPx() }
        val usable = (heightPx - padPx * 2f).coerceAtLeast(1f)
        val thumbPx = (fractionState * usable).coerceIn(min(with(density) { minThumb.toPx() }, usable), usable)
        val travel = (usable - thumbPx).coerceAtLeast(0f)

        Canvas(
            Modifier
                .fillMaxHeight()
                .width(18.dp)
                .pointerInput(Unit) {
                    fun fractionAt(y: Float): Float =
                        if (travel <= 0f) 0f else ((y - padPx - thumbPx / 2f) / travel).coerceIn(0f, 1f)

                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            scrubbing = true
                            scrubCallback(fractionAt(offset.y))
                        },
                        onDragEnd = { scrubbing = false },
                        onDragCancel = { scrubbing = false },
                    ) { change, _ ->
                        scrubCallback(fractionAt(change.position.y))
                    }
                },
        ) {
            val centerX = size.width / 2f
            val trackWidth = 2.dp.toPx()
            val thumbWidth = 4.dp.toPx()

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(centerX - trackWidth / 2f, padPx),
                size = Size(trackWidth, usable),
                cornerRadius = CornerRadius(trackWidth / 2f),
            )
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(centerX - thumbWidth / 2f, padPx + progressState * travel),
                size = Size(thumbWidth, thumbPx),
                cornerRadius = CornerRadius(thumbWidth / 2f),
            )
        }
    }
}

/** Maps a 0f..1f scrub position onto an item index. */
internal fun scrubIndex(fraction: Float, count: Int): Int {
    if (count <= 1) return 0
    return (fraction.coerceIn(0f, 1f) * (count - 1)).toInt().coerceIn(0, count - 1)
}

/** Continuous scroll position of a lazy list, in items. */
internal fun listProgress(firstIndex: Int, offsetIntoItem: Float, itemSize: Float, count: Int): Float {
    if (count <= 1) return 0f
    val within = if (itemSize > 0f) offsetIntoItem / itemSize else 0f
    return ((firstIndex + within) / (count - 1)).coerceIn(0f, 1f)
}
