package io.github.christian1297.ringspot

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Drag to reorder inside a LazyColumn, without extra libraries. Only items whose key is in
 * [movable] take part. [onMove] swaps two keys in the shown list; [onDrop] saves the result.
 */
class ReorderState(
    private val list: LazyListState,
    private val movable: () -> Set<Any>,
    private val onMove: (from: Any, to: Any) -> Unit,
    private val onDrop: () -> Unit,
) {
    var dragging by mutableStateOf<Any?>(null)
        private set
    /** Vertical offset of the dragged item from its place in the layout. */
    var offset by mutableFloatStateOf(0f)
        private set

    fun start(key: Any) {
        dragging = key
        offset = 0f
    }

    fun drag(dy: Float) {
        val key = dragging ?: return
        offset += dy
        val items = list.layoutInfo.visibleItemsInfo
        val current = items.firstOrNull { it.key == key } ?: return
        val center = current.offset + offset + current.size / 2f
        val target = items.firstOrNull {
            it.key != key && it.key in movable() && center > it.offset && center < it.offset + it.size
        } ?: return
        // After the swap the item sits where the target was; keep it under the finger.
        val newOffset = if (target.offset > current.offset) target.offset + target.size - current.size else target.offset
        onMove(key, target.key)
        offset -= newOffset - current.offset
    }

    fun end() {
        if (dragging == null) return
        dragging = null
        offset = 0f
        onDrop()
    }
}

/** Drag handle: dragging it moves the item with [key]. */
fun Modifier.reorderHandle(state: ReorderState, key: Any): Modifier = pointerInput(key) {
    detectDragGestures(
        onDragStart = { state.start(key) },
        onDragEnd = { state.end() },
        onDragCancel = { state.end() },
        onDrag = { change, amount ->
            change.consume()
            state.drag(amount.y)
        },
    )
}
