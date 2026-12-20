package com.wallosapp.android.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Dragging rows of a list into a new order. [items] is the order shown, which
 * follows the finger and is then handed to [save]; if that fails it goes back.
 */
class Reorder<T>(
    stored: List<T>,
    private val key: (T) -> Long,
    private val list: LazyListState,
    private val scope: CoroutineScope,
) {
    var stored = stored
        set(value) {
            if (field == value) return
            field = value
            items = value
        }
    var items by mutableStateOf(stored)
        private set
    var dragged by mutableStateOf<Long?>(null)
        private set
    /** How far the dragged row is from its place in the list. */
    var offset by mutableFloatStateOf(0f)
        private set

    /** Rows of the list that come before the first of [items]. */
    var before = 0
    var save: suspend (List<T>) -> Boolean = { true }

    fun start(id: Long) {
        dragged = id
        offset = 0f
    }

    fun drag(by: Float) {
        offset += by
        settle()
    }

    fun end() {
        dragged = null
        offset = 0f
        commit()
    }

    /** One place up or down, for those who do not drag. */
    fun move(id: Long, by: Int): Boolean {
        val from = items.indexOfFirst { key(it) == id }
        val to = from + by
        if (from < 0 || to !in items.indices) return false
        items = items.toMutableList().apply { add(to, removeAt(from)) }
        commit()
        return true
    }

    private fun commit() {
        val order = items
        if (order.map(key) == stored.map(key)) return
        scope.launch { if (!save(order)) items = stored }
    }

    /** Takes the place of whichever row the dragged one is now over. */
    private fun settle() {
        val id = dragged ?: return
        val from = items.indexOfFirst { key(it) == id }
        val visible = list.layoutInfo.visibleItemsInfo
        val own = visible.firstOrNull { it.key == id } ?: return
        // Not laid out again since the last move.
        if (own.index != from + before) return
        val middle = own.offset + offset + own.size / 2
        val over = visible.firstOrNull { it.key != id && middle >= it.offset && middle <= it.offset + it.size } ?: return
        val to = items.indexOfFirst { key(it) == over.key }
        if (to < 0) return
        // The list holds on to its first row; moving that one must not scroll it.
        if (minOf(from, to) + before <= list.firstVisibleItemIndex) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        items = items.toMutableList().apply { add(to, removeAt(from)) }
        val place = if (to > from) over.offset + over.size - own.size else over.offset
        offset += own.offset - place
    }

    /** Scrolls while the dragged row is held past an end of the list. */
    suspend fun scroll() {
        while (true) {
            withFrameNanos {}
            val id = dragged ?: return
            val layout = list.layoutInfo
            val own = layout.visibleItemsInfo.firstOrNull { it.key == id } ?: continue
            val top = own.offset + offset
            val over = when {
                top < layout.viewportStartOffset -> top - layout.viewportStartOffset
                top + own.size > layout.viewportEndOffset - layout.afterContentPadding ->
                    top + own.size - (layout.viewportEndOffset - layout.afterContentPadding)
                else -> 0f
            }
            if (over == 0f) continue
            offset += list.scrollBy(over.coerceIn(-24f, 24f))
            settle()
        }
    }
}

@Composable
fun <T> rememberReorder(
    stored: List<T>,
    key: (T) -> Long,
    list: LazyListState,
    before: Int,
    save: suspend (List<T>) -> Boolean,
): Reorder<T> {
    val scope = rememberCoroutineScope()
    val reorder = remember(list) { Reorder(stored, key, list, scope) }
    reorder.stored = stored
    reorder.before = before
    reorder.save = save
    LaunchedEffect(reorder.dragged) { if (reorder.dragged != null) reorder.scroll() }
    return reorder
}

/** The grip a row is dragged by. */
@Composable
fun <T> DragHandle(reorder: Reorder<T>, id: Long) {
    val label = stringResource(R.string.reorder)
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    Icon(
        painterResource(R.drawable.ic_drag),
        contentDescription = null,
        Modifier
            .pointerInput(id) {
                detectDragGestures(
                    onDragStart = { reorder.start(id) },
                    onDragEnd = { reorder.end() },
                    onDragCancel = { reorder.end() },
                    onDrag = { change, amount ->
                        change.consume()
                        reorder.drag(amount.y)
                    },
                )
            }
            .semantics {
                contentDescription = label
                customActions = listOf(
                    CustomAccessibilityAction(up) { reorder.move(id, -1) },
                    CustomAccessibilityAction(down) { reorder.move(id, 1) },
                )
            }
            // Room for a finger around it.
            .padding(vertical = 12.dp, horizontal = 4.dp)
            .size(24.dp),
    )
}
