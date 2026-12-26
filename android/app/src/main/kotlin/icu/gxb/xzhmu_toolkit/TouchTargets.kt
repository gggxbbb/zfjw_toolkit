package icu.gxb.xzhmu_toolkit

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced

// 按实际排版查找手指下的元素，兼容换行、跨节和并排的课次。
internal class TouchTargets<T : Any> {
    private lateinit var layout: LayoutCoordinates
    private val items = mutableMapOf<T, LayoutCoordinates>()

    val container = Modifier.onPlaced { layout = it }
    fun item(value: T) = Modifier.onPlaced { items[value] = it }

    fun at(position: Offset): T? = items.entries.firstOrNull { (_, child) ->
        child.isAttached && position in layout.localBoundingBoxOf(child, clipBounds = false)
    }?.key
}
