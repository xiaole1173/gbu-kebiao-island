// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.util.UUID

/**
 * 可长按拖拽排序的竖向列表（纯 Compose 实现，不引第三方库）。
 *
 * 用在「外观」页里调整底部菜单的顺序：长按某一行后上下拖，松手时 [onReorder] 拿到新顺序。
 * 不做成"拖到屏幕边缘自动滚屏"——菜单只有几项，一屏放得下，加了反而容易误触。
 */
@Composable
fun <T> DragReorderColumn(
    items: List<T>,
    keyOf: (T) -> String,
    onReorder: (List<T>) -> Unit,
    modifier: Modifier = Modifier,
    rowHeight: androidx.compose.ui.unit.Dp = 56.dp,
    row: @Composable (item: T, dragging: Boolean, index: Int) -> Unit
) {
    // 本地副本：拖动过程中只改这份，松手才回调（避免每帧写 DataStore）
    val order = remember(items) {
        val s = mutableStateListOf<T>()
        s.addAll(items)
        s
    }
    var draggingIndex by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableStateOf(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val rowPx = with(density) { rowHeight.toPx() }

    LaunchedEffect(items) {
        // 外部顺序变了（例如用户改了别的设置导致重建），同步回来
        val same = order.size == items.size && order.indices.all { keyOf(order[it]) == keyOf(items[it]) }
        if (!same) {
            order.clear()
            order.addAll(items)
        }
    }

    androidx.compose.foundation.layout.Column(modifier = modifier.fillMaxWidth()) {
        order.forEachIndexed { index, item ->
            val isDragging = index == draggingIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        if (isDragging) {
                            translationY = dragOffset
                            shadowElevation = 12f
                            scaleX = 1.02f
                            scaleY = 1.02f
                        }
                    }
                    .onSizeChanged { }
                    .pointerInput(order.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggingIndex = index
                                dragOffset = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffset += dragAmount.y
                                // 每越过半行的距离就换位，交换后把 offset 回退一行，视觉上跟手
                                while (dragOffset > rowPx / 2f &&
                                    draggingIndex >= 0 && draggingIndex < order.lastIndex
                                ) {
                                    val from = draggingIndex
                                    val to = from + 1
                                    val moved = order[from]
                                    order[from] = order[to]
                                    order[to] = moved
                                    draggingIndex = to
                                    dragOffset -= rowPx
                                }
                                while (dragOffset < -rowPx / 2f &&
                                    draggingIndex > 0
                                ) {
                                    val from = draggingIndex
                                    val to = from - 1
                                    val moved = order[from]
                                    order[from] = order[to]
                                    order[to] = moved
                                    draggingIndex = to
                                    dragOffset += rowPx
                                }
                            },
                            onDragEnd = {
                                draggingIndex = -1
                                dragOffset = 0f
                                onReorder(order.toList())
                            },
                            onDragCancel = {
                                draggingIndex = -1
                                dragOffset = 0f
                                onReorder(order.toList())
                            }
                        )
                    }
            ) {
                row(item, isDragging, index)
            }
        }
    }
}

/** 生成一个稳定的自定义背景 id。 */
fun newBackgroundId(): String = UUID.randomUUID().toString()