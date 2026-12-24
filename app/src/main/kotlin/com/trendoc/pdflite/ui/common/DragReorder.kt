package com.trendoc.pdflite.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

class DragReorderState(
    private val draggingIndexState: MutableState<Int?>,
    private val dragOffsetState: MutableState<Float>,
    private val rowHeightPx: () -> Float,
    private val itemCount: () -> Int,
    private val onMove: (from: Int, to: Int) -> Unit
) {
    val draggingIndex: Int? get() = draggingIndexState.value
    val dragOffsetPx: Float get() = dragOffsetState.value

    fun onDragStart(index: Int) {
        draggingIndexState.value = index
        dragOffsetState.value = 0f
    }

    fun onDrag(deltaY: Float) {
        var index = draggingIndexState.value ?: return
        var offset = dragOffsetState.value + deltaY
        val rowHeight = rowHeightPx()
        if (rowHeight > 0f) {
            val count = itemCount()
            while (offset > rowHeight / 2 && index < count - 1) {
                onMove(index, index + 1)
                offset -= rowHeight
                index += 1
            }
            while (offset < -rowHeight / 2 && index > 0) {
                onMove(index, index - 1)
                offset += rowHeight
                index -= 1
            }
        }
        draggingIndexState.value = index
        dragOffsetState.value = offset
    }

    fun onDragEnd() {
        draggingIndexState.value = null
        dragOffsetState.value = 0f
    }
}

@Composable
fun rememberDragReorderState(
    rowHeightPx: () -> Float,
    itemCount: () -> Int,
    onMove: (from: Int, to: Int) -> Unit
): DragReorderState {
    val draggingIndexState = remember { mutableStateOf<Int?>(null) }
    val dragOffsetState = remember { mutableStateOf(0f) }
    return DragReorderState(draggingIndexState, dragOffsetState, rowHeightPx, itemCount, onMove)
}
