package com.example.pitstoprecommender.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

private val ThumbSize = 32.dp
private val TrackHeight = 8.dp
private val TrackColor = Color.Black.copy(alpha = 0.7f)
private val ThumbTop = Color(0xFF6DC3E3)
private val ThumbBand = Color(0xFF2A7EA6)
private val ThumbBottom = Color(0xFF4FA6D0)

/** Kept so PlannerScreen still compiles. The slider no longer blurs its background. */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Custom slider drawn on a canvas. The track runs edge to edge behind the thumb,
 * with no gap, to match the mockup. Dragging and tapping both update the value.
 */
@Composable
fun PitstopSlider(
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val thumbRadius = with(density) { ThumbSize.toPx() / 2f }
    val trackHeight = with(density) { TrackHeight.toPx() }
    val span = range.endInclusive - range.start
    val fraction = if (span == 0f) 0f else ((value - range.start) / span).coerceIn(0f, 1f)

    // Maps a horizontal position to a value. The thumb centre moves between the two radii,
    // so the value at the very edge of the slider is still reachable.
    fun valueAt(x: Float, width: Float): Float {
        val usable = (width - 2 * thumbRadius).coerceAtLeast(1f)
        val f = ((x - thumbRadius) / usable).coerceIn(0f, 1f)
        return range.start + f * span
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(ThumbSize)
            .pointerInput(range) {
                detectTapGestures(
                    onTap = { offset ->
                        onChange(valueAt(offset.x, size.width.toFloat()))
                        onValueChangeFinished?.invoke()
                    },
                )
            }
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> onChange(valueAt(offset.x, size.width.toFloat())) },
                    onDragEnd = { onValueChangeFinished?.invoke() },
                    onDragCancel = { onValueChangeFinished?.invoke() },
                ) { change, _ ->
                    change.consume()
                    onChange(valueAt(change.position.x, size.width.toFloat()))
                }
            },
    ) {
        val cy = size.height / 2f
        val left = thumbRadius
        val right = size.width - thumbRadius

        // Track: spans from the left thumb centre to the right thumb centre.
        drawRoundRect(
            color = TrackColor,
            topLeft = Offset(left, cy - trackHeight / 2f),
            size = Size(right - left, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f),
        )

        // Thumb: glossy orb, sky at the top, deep blue band in the middle, blue at the bottom.
        val cx = left + fraction * (right - left)
        drawCircle(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(0f to ThumbTop, 0.55f to ThumbBand, 1f to ThumbBottom),
                startY = cy - thumbRadius,
                endY = cy + thumbRadius,
            ),
            radius = thumbRadius,
            center = Offset(cx, cy),
        )
    }
}