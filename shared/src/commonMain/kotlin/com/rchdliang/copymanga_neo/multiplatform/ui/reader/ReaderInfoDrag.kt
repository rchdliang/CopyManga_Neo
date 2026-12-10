package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoItem
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoPosition
import com.rchdliang.copymanga_neo.domain.model.ReaderInfoSettings

internal fun ReaderInfoSettings.withDraggedPositions(positions: Map<ReaderInfoItem, Offset>): ReaderInfoSettings =
    positions.entries.fold(this) { settings, (item, point) ->
        settings.update(item) {
            it.copy(position = ReaderInfoPosition.CUSTOM, horizontalFraction = point.x, verticalFraction = point.y)
        }
    }

/** 空白处也能结束调整，即使信息项被拖到按钮上。 */
@Composable
internal fun ReaderInfoEditingBackdrop(onDone: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .25f))
        .clickable(interactionSource = null, indication = null, onClickLabel = "完成位置调整", onClick = onDone),
        contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("拖动信息调整位置", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onDone) { Text("完成") }
            }
        }
    }
}

@Composable
internal fun readerInfoDragModifier(
    item: ReaderInfoItem, freeArea: () -> LayoutCoordinates?,
    onDrop: (Float, Float) -> Unit
): Modifier {
    var label by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var translation by remember { mutableStateOf(Offset.Zero) }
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
                if (released && translation != Offset.Zero) {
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
