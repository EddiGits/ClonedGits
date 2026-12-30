package com.usage.claudewidget.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

/** What a finger does to the rows of a list, known by their keys. */
@Stable
internal class Hold(val list: LazyListState) {
    /** The row under the finger since it was held, and whether it has left its place. */
    var key by mutableStateOf<String?>(null)
        private set
    var moving by mutableStateOf(false)
        private set
    var y by mutableFloatStateOf(0f)
        private set

    fun start(at: Float) {
        key = under(at)?.first
        moving = false
        y = at
    }

    fun move(to: Float) {
        moving = true
        y = to
    }

    fun end() {
        key = null
        moving = false
    }

    /** The row at [at], and whether the finger is on its lower half. */
    fun under(at: Float): Pair<String, Boolean>? = list.layoutInfo.visibleItemsInfo
        .firstOrNull { at >= it.offset && at < it.offset + it.size }
        ?.let { item -> (item.key as? String)?.let { it to (at - item.offset > item.size / 2f) } }
}

private const val OPTIONS_AFTER_MS = 350L

/**
 * Hold a row, then either drag it or keep still for its options. It sees each touch before the list
 * and its rows do: once a row is held, neither a tap on it nor scrolling comes of the same touch.
 */
@Composable
internal fun Modifier.holdRows(
    hold: Hold,
    canDrag: Boolean,
    onHeld: () -> Unit,
    onOptions: (String) -> Unit,
    onDrop: (key: String, over: String, low: Boolean) -> Unit,
): Modifier {
    // The gesture outlives many drawings; these are always those of the last one.
    val drag by rememberUpdatedState(canDrag)
    val held by rememberUpdatedState(onHeld)
    val options by rememberUpdatedState(onOptions)
    val drop by rememberUpdatedState(onDrop)
    return pointerInput(hold) { awaitEachGesture { holdOne(hold, { drag }, { held() }, { options(it) }, { a, b, c -> drop(a, b, c) }) } }
}

private suspend fun AwaitPointerEventScope.holdOne(
    hold: Hold,
    canDrag: () -> Boolean,
    onHeld: () -> Unit,
    onOptions: (String) -> Unit,
    onDrop: (key: String, over: String, low: Boolean) -> Unit,
) {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val slop = viewConfiguration.touchSlop
    fun far(at: Offset, from: Offset) = (at - from).getDistance() > slop
    val left = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed || far(change.position, down.position)) break
        }
        true
    }
    if (left != null) return // a tap or a scroll
    hold.start(down.position.y)
    val key = hold.key ?: return
    onHeld()
    try {
        var options = false
        while (true) {
            val event = if (hold.moving || options) awaitPointerEvent(PointerEventPass.Initial)
            else withTimeoutOrNull(OPTIONS_AFTER_MS) { awaitPointerEvent(PointerEventPass.Initial) }
            if (event == null) {
                options = true
                onOptions(key)
                continue
            }
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            change.consume()
            if (!change.pressed) {
                if (hold.moving) hold.under(change.position.y)?.let { (over, low) -> onDrop(key, over, low) }
                else if (!options) onOptions(key)
                break
            }
            if (!options && canDrag() && (hold.moving || far(change.position, down.position))) hold.move(change.position.y)
        }
    } finally {
        hold.end()
    }
}

/** Scrolls on while a row is dragged near the top or the bottom. */
@Composable
internal fun ScrollAtTheEdges(hold: Hold) {
    LaunchedEffect(hold.moving) {
        while (hold.moving) {
            val height = hold.list.layoutInfo.viewportSize.height
            val edge = height / 7f
            val by = when {
                hold.y < edge -> hold.y - edge
                hold.y > height - edge -> hold.y - (height - edge)
                else -> 0f
            }
            if (by != 0f) hold.list.scrollBy(by / 5)
            delay(16)
        }
    }
}
