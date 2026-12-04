package io.github.christian1297.ringspot

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Drag to reorder inside a LazyColumn, without extra libraries. Only items whose key is in
 * [movable] take part. [onMove] swaps two keys in the shown list; [onDrop] saves the result.
 * Held near the top or bottom edge (within [edge] pixels), the list scrolls by itself, at most
 * [maxSpeed] pixels per frame, so a rule can be moved past the visible part of the list.
 */
class ReorderState(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val edge: Float,
    private val maxSpeed: Float,
    private val movable: () -> Set<Any>,
    private val onMove: (from: Any, to: Any) -> Unit,
    private val onDrop: () -> Unit,
) {
    var dragging by mutableStateOf<Any?>(null)
        private set
    /** Vertical offset of the dragged item from its place in the layout. */
    var offset by mutableFloatStateOf(0f)
        private set

    private var autoScroll: Job? = null

    fun start(key: Any) {
        dragging = key
        offset = 0f
        autoScroll?.cancel()
        // Runs only while a rule is being dragged; one step per frame.
        autoScroll = scope.launch {
            while (dragging != null) {
                withFrameNanos { }
                val speed = edgeSpeed()
                if (speed == 0f) continue
                val used = list.scrollBy(speed)
                // The list moved under the item: keep the item under the finger.
                offset += used
                swapIfNeeded()
            }
        }
    }

    fun drag(dy: Float) {
        if (dragging == null) return
        offset += dy
        swapIfNeeded()
    }

    fun end() {
        if (dragging == null) return
        autoScroll?.cancel()
        autoScroll = null
        dragging = null
        offset = 0f
        onDrop()
    }

    /** Swaps the dragged item with the one under its center, if any. */
    private fun swapIfNeeded() {
        val key = dragging ?: return
        val items = list.layoutInfo.visibleItemsInfo
        val current = items.firstOrNull { it.key == key } ?: return
        val center = current.offset + offset + current.size / 2f
        val target = items.firstOrNull {
            it.key != key && it.key in movable() && center > it.offset && center < it.offset + it.size
        } ?: return
        // The list keeps its first visible item in place by key: if that item takes part in the swap,
        // the list would jump along with it. So the current scroll position is asked for explicitly.
        val firstIndex = list.firstVisibleItemIndex
        val firstOffset = list.firstVisibleItemScrollOffset
        val keepPosition = current.index == firstIndex || target.index == firstIndex
        // After the swap the item sits where the target was; keep it under the finger.
        val newOffset = if (target.offset > current.offset) target.offset + target.size - current.size else target.offset
        onMove(key, target.key)
        offset -= newOffset - current.offset
        if (keepPosition) list.requestScrollToItem(firstIndex, firstOffset)
    }

    /** Scroll step for this frame: grows the deeper the dragged item reaches into the edge zone. */
    private fun edgeSpeed(): Float {
        val key = dragging ?: return 0f
        val info = list.layoutInfo
        val current = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return 0f
        val center = current.offset + offset + current.size / 2f
        // Visible part of the list, without the padding at the ends (the button sits in the bottom one).
        val top = (info.viewportStartOffset + info.beforeContentPadding).toFloat()
        val bottom = (info.viewportEndOffset - info.afterContentPadding).toFloat()
        return when {
            center < top + edge && list.canScrollBackward -> -maxSpeed * ((top + edge - center) / edge).coerceAtMost(1f)
            center > bottom - edge && list.canScrollForward -> maxSpeed * ((center - bottom + edge) / edge).coerceAtMost(1f)
            else -> 0f
        }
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
