package com.usage.claudewidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.usage.claudewidget.data.ChannelLinks

/**
 * Rows that can be dragged to another place. Each [row] puts the modifier it gets on its handle.
 * The rows only make room while a finger is down; [onMove] is told once it lets go.
 */
@Composable
internal fun <T> DragColumn(
    items: List<T>,
    idOf: (T) -> String,
    onMove: (id: String, to: Int) -> Unit,
    /** Below each row; the color and [shape] behind the one that is held stop short of it. */
    gap: Dp = 0.dp,
    held: Color = MaterialTheme.colorScheme.primaryContainer,
    shape: Shape = RectangleShape,
    row: @Composable (item: T, handle: Modifier) -> Unit,
) {
    val heights = remember { mutableStateMapOf<String, Int>() }
    var dragged by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    // A drag outlives the drawing it started in, so it asks for these afresh.
    val now by rememberUpdatedState(items)
    val moved by rememberUpdatedState(onMove)

    fun from() = now.indexOfFirst { idOf(it) == dragged }
    fun to() = ChannelLinks.dropPlace(now.map { heights[idOf(it)] ?: 0 }, from(), offset)

    val from = from()
    val to = if (from < 0) -1 else to()
    Column(Modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item ->
            val id = idOf(item)
            key(id) {
                val room = (heights[dragged] ?: 0).toFloat()
                val shift = when {
                    from < 0 -> 0f
                    i == from -> offset
                    i in from + 1..to -> -room
                    i in to until from -> room
                    else -> 0f
                }
                val handle = Modifier.pointerInput(id) {
                    detectDragGestures(
                        onDragStart = { dragged = id; offset = 0f },
                        onDragCancel = { dragged = null },
                        onDragEnd = {
                            val place = if (from() < 0) -1 else to()
                            val changed = place >= 0 && place != from()
                            dragged = null
                            if (changed) moved(id, place)
                        },
                    ) { change, by ->
                        change.consume()
                        offset += by.y
                    }
                }
                Box(
                    Modifier.fillMaxWidth()
                        .zIndex(if (i == from) 1f else 0f)
                        .onSizeChanged { heights[id] = it.height }
                        .graphicsLayer { translationY = shift }
                        .padding(bottom = gap)
                        .background(if (i == from) held else Color.Transparent, shape),
                ) { row(item, handle) }
            }
        }
    }
}
