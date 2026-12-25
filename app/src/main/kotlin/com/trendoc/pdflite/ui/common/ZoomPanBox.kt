package com.trendoc.pdflite.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs

fun zoomedOffset(
    offset: Offset,
    pan: Offset,
    focusFromCenter: Offset,
    oldScale: Float,
    newScale: Float
): Offset {
    if (!focusFromCenter.isSpecified) return offset + pan
    return offset + pan + (focusFromCenter - offset) * (1f - newScale / oldScale)
}

class ZoomPanState(
    val minScale: Float = 1f,
    val maxScale: Float = 6f
) {
    var scale by mutableStateOf(1f)
        internal set
    var offset by mutableStateOf(Offset.Zero)
        internal set

    val isZoomed: Boolean get() = scale > 1.01f

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    fun zoomBy(factor: Float) {
        val newScale = (scale * factor).coerceIn(minScale, maxScale)
        offset = if (newScale <= minScale) Offset.Zero else offset * (newScale / scale)
        scale = newScale
    }

    fun focusOn(xPx: Float, yPx: Float, viewportWidthPx: Float, viewportHeightPx: Float, targetScale: Float) {
        val s = targetScale.coerceIn(minScale, maxScale)
        val cx = viewportWidthPx / 2f
        val cy = viewportHeightPx / 2f
        scale = s
        offset = clampOffset(
            Offset(-(xPx - cx) * s, -(yPx - cy) * s),
            s, viewportWidthPx, viewportHeightPx
        )
    }

    fun viewportToContent(position: Offset, viewportWidthPx: Float, viewportHeightPx: Float): Offset {
        val cx = viewportWidthPx / 2f
        val cy = viewportHeightPx / 2f
        return Offset(
            cx + (position.x - cx - offset.x) / scale,
            cy + (position.y - cy - offset.y) / scale
        )
    }

    internal fun clampOffset(
        candidate: Offset,
        s: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float
    ): Offset {
        val boundX = (viewportWidthPx * (s - 1f) / 2f).coerceAtLeast(0f)
        val boundY = (viewportHeightPx * (s - 1f) / 2f).coerceAtLeast(0f)
        return Offset(
            candidate.x.coerceIn(-boundX, boundX),
            candidate.y.coerceIn(-boundY, boundY)
        )
    }
}

@Composable
fun rememberZoomPanState(minScale: Float = 1f, maxScale: Float = 6f): ZoomPanState =
    remember(minScale, maxScale) { ZoomPanState(minScale, maxScale) }

@Composable
fun ZoomPanBox(
    state: ZoomPanState,
    modifier: Modifier = Modifier,
    onTap: ((Offset) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportWidthPx = constraints.maxWidth.toFloat()
        val viewportHeightPx = constraints.maxHeight.toFloat()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewportWidthPx, viewportHeightPx) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var travelled = 0f
                        var transforming = false
                        var multiTouchSeen = false

                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount > 1) multiTouchSeen = true

                            if (pressedCount > 1) {
                                val newScale = (state.scale * event.calculateZoom())
                                    .coerceIn(state.minScale, state.maxScale)
                                val pan = event.calculatePan()
                                val center = Offset(viewportWidthPx / 2f, viewportHeightPx / 2f)
                                val focus = event.calculateCentroid(useCurrent = false)
                                val moved = zoomedOffset(
                                    state.offset,
                                    pan,
                                    if (focus.isSpecified) focus - center else Offset.Unspecified,
                                    state.scale,
                                    newScale
                                )
                                state.scale = newScale
                                state.offset = state.clampOffset(
                                    if (newScale <= state.minScale) Offset.Zero else moved,
                                    newScale, viewportWidthPx, viewportHeightPx
                                )
                                transforming = true
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (state.isZoomed) {
                                val pan = event.calculatePan()
                                if (!transforming) {
                                    travelled += pan.getDistance()
                                    if (travelled > slop) transforming = true
                                }
                                if (transforming) {
                                    val before = state.offset
                                    val after = state.clampOffset(
                                        before + pan,
                                        state.scale, viewportWidthPx, viewportHeightPx
                                    )
                                    state.offset = after
                                    val blockedVertically = abs(pan.y) > abs(pan.x) &&
                                        abs(after.y - before.y) < 0.5f
                                    if (!blockedVertically) {
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = state.scale,
                        scaleY = state.scale,
                        translationX = state.offset.x,
                        translationY = state.offset.y
                    ),
                content = content
            )
        }
    }
}
