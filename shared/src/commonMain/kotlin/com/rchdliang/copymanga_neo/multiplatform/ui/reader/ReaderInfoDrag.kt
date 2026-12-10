package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem

@Composable
internal fun readerInfoDragModifier(
    item: ReaderInfoItem, freeArea: () -> LayoutCoordinates?, onSelect: () -> Unit,
    onDrop: (Float, Float) -> Unit
): Modifier {
    var label by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var translation by remember { mutableStateOf(Offset.Zero) }
    val select by rememberUpdatedState(onSelect)
    val drop by rememberUpdatedState(onDrop)
    return Modifier.onGloballyPositioned { label = it }.pointerInput(item) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val area = freeArea() ?: return@awaitEachGesture
            val source = label ?: return@awaitEachGesture
            if (!area.isAttached || !source.isAttached) return@awaitEachGesture
            down.consume()
            val origin = area.localPositionOf(source, Offset.Zero)
            val maxX = (area.size.width - source.size.width).coerceAtLeast(0).toFloat()
            val maxY = (area.size.height - source.size.height).coerceAtLeast(0).toFloat()
            var pointer = origin
            try {
                val released = drag(down.id) { change ->
                    pointer += change.positionChange()
                    translation = Offset(pointer.x.coerceIn(0f, maxX), pointer.y.coerceIn(0f, maxY)) - origin
                    change.consume()
                }
                if (released && pointer == origin) select()
                else if (released && translation != Offset.Zero) {
                    val end = origin + translation
                    drop(if (maxX > 0f) end.x / maxX else 0.5f, if (maxY > 0f) end.y / maxY else 0.5f)
                }
            } finally {
                translation = Offset.Zero
            }
        }
    }.graphicsLayer {
        translationX = translation.x
        translationY = translation.y
    }
}
