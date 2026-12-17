// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.gbu.classisland.ui.appearance.LocalAppearance
import com.gbu.classisland.ui.appearance.NavEntry
import com.gbu.classisland.ui.appearance.normalizeNavOrder
import com.gbu.classisland.ui.screens.AppearanceScreen
import com.gbu.classisland.ui.screens.AcademicScreen
import com.gbu.classisland.ui.screens.SettingsScreen
import com.gbu.classisland.ui.screens.TodayScreen
import com.gbu.classisland.ui.screens.WeekScreen
import com.gbu.classisland.ui.screens.AppearanceViewModel

/** 顶层路由。 */
sealed class Screen(val route: String, val label: String) {
    data object Week : Screen("week", "周课表")
    data object Today : Screen("today", "今日")
    data object Academic : Screen("academic", "学业")
    data object Settings : Screen("settings", "设置")
    data object Appearance : Screen("appearance", "外观")
}

/** 页面切换动画时长（短淡入淡出：避免新旧页面长时间同时渲染导致的切页卡顿）。 */
private val pageAnim = tween<Float>(260)

/** 页面切换：淡入淡出 + 轻微横向位移（旧版只有 140ms 纯淡入，太快且无位移，看起来像"没动画"）。 */
private val pageSlide = tween<androidx.compose.ui.unit.IntOffset>(300)

/** 起始路由在默认菜单顺序里的位置（用于方向判断的初值）。 */
private fun startIndexOf(route: String): Int =
    com.gbu.classisland.ui.appearance.NavEntry.entries.indexOfFirst { it.route == route }
        .let { if (it >= 0) it else 0 }

@Composable
fun AppNavHost(
    initialRoute: String = Screen.Week.route,
    appearanceViewModel: AppearanceViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val navController = rememberNavController()
    val appearanceSettings by appearanceViewModel.appearance.collectAsState()
    val app = LocalAppearance.current
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route

    /**
     * 顶层页面切换（底部菜单项 / 设置页的「外观」入口共用同一套语义）。
     *
     * 关键：从设置页进外观也必须走这套 popUpTo(saveState) + restoreState。
     * 以前从设置页直接 navigate("appearance") 把外观压在设置之上，之后点底部的「设置」时，
     * restoreState 会把"设置 + 压在它上面的外观"整套恢复回来，结果人还停在外观页，
     * 必须按一次系统返回才能回到设置。把外观当普通顶层页切换后，底部每个入口都能直达。
     */
    fun switchTopLevel(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 底部菜单项：顺序来自外观设置，且一定包含 周课表/今日/设置
    val navItems = remember(appearanceSettings.navOrder, appearanceSettings.appearanceNavIndex) {
        normalizeNavOrder(
            appearanceSettings.navOrder,
            appearanceSettings.appearanceNavIndex >= 0
        )
    }

    // 拖拽排序的本地顺序（松手才提交，避免每帧写盘）
    val localOrder = remember { mutableStateListOf<NavEntry>() }
    LaunchedEffect(navItems) {
        val same = localOrder.size == navItems.size && localOrder.indices.all { localOrder[it] == navItems[it] }
        if (!same) {
            localOrder.clear()
            localOrder.addAll(navItems)
        }
    }

    var draggingRoute by remember { mutableStateOf<String?>(null) }

    // 记录上一次停留的底部页索引，用于判断切页方向（右切 → 新页从右进；左切 → 从左进）
    var lastIndex by remember { mutableIntStateOf(startIndexOf(initialRoute)) }
    fun indexOfRoute(route: String?): Int {
        if (route == null) return lastIndex
        val i = localOrder.indexOfFirst { it.route == route }
        return if (i >= 0) i else lastIndex
    }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var itemWidthPx by remember { mutableStateOf(0f) }

    com.gbu.classisland.ui.appearance.AppearanceBackground(appearance = app) {
    Scaffold(
        containerColor = Color.Transparent,
        // 必须显式给 contentColor：容器色改成透明后，Scaffold 不再自动推导，
        // LocalContentColor 会掉回默认黑色 —— 深色模式下就是"黑字压黑底"看不清。
        contentColor = MaterialTheme.colorScheme.onSurface,
        // Scaffold 默认会把 innerPadding 设为系统栏（状态栏+导航栏）高度，
        // 背景在 Scaffold 外层铺满整屏，内容用 innerPadding 避开系统栏：
        // 这样背景是连续的一整张，只有"内容"避让，不会出现上中下三段割裂。
        bottomBar = {
            val navTint = if (app.dark) Color(0xFF0C1013) else Color(0xFFFFFFFF)
            // 自定义图片背景：不加任何底板/渐变（半透明白罩在深色图上就是一条难看的灰带），
            // 而是根据背景实际明暗切换导航图标/文字颜色——背景深就用浅色图标，背景浅就用深色图标。
            // 无背景或内置底色：沿用主题配色，无背景时给一条实色底。
            val navLight = app.navForegroundIsLight()
            val navSelected = when (navLight) {
                true -> Color.White
                false -> Color(0xFF15171A)
                null -> MaterialTheme.colorScheme.primary
            }
            val navUnselected = when (navLight) {
                true -> Color.White.copy(alpha = 0.82f)
                false -> Color(0xFF15171A).copy(alpha = 0.78f)
                null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
            }
            val navIndicator = when (navLight) {
                true -> Color.White.copy(alpha = 0.18f)
                false -> Color(0xFF15171A).copy(alpha = 0.12f)
                null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            }
            NavigationBar(
                // 延伸到系统导航条后面，背景一路到底，避免底部留一条系统色
                containerColor = if (app.hasBackground) Color.Transparent else navTint,
                tonalElevation = 0.dp
            ) {
                localOrder.forEachIndexed { index, entry ->
                    val dragged = draggingRoute == entry.route
                    val draggedElevation by animateFloatAsState(
                        targetValue = if (dragged) 8f else 0f,
                        label = "navDragElevation"
                    )
                    NavigationBarItem(
                        selected = navController.currentBackStackEntryAsState().value
                            ?.destination?.hierarchy?.any { it.route == entry.route } == true,
                        onClick = { switchTopLevel(entry.route) },
                        icon = {
                            Icon(
                                painter = painterResource(entry.iconRes),
                                contentDescription = entry.label,
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = { Text(entry.label, maxLines = 1) },
                        alwaysShowLabel = true,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = navSelected,
                            selectedTextColor = navSelected,
                            unselectedIconColor = navUnselected,
                            unselectedTextColor = navUnselected,
                            indicatorColor = navIndicator
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .onSizeChanged { if (itemWidthPx == 0f) itemWidthPx = it.width.toFloat() }
                            .zIndex(if (dragged) 1f else 0f)
                            .graphicsLayer {
                                if (dragged) {
                                    translationX = dragOffsetX
                                    translationY = -12f
                                    shadowElevation = draggedElevation
                                    scaleX = 1.08f
                                    scaleY = 1.08f
                                }
                            }
                            .pointerInput(localOrder.size, itemWidthPx) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingRoute = entry.route
                                        dragOffsetX = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        val w = itemWidthPx / 2f
                                        if (w > 0f) {
                                            while (dragOffsetX > w && draggingRoute != null) {
                                                val from = localOrder.indexOfFirst { it.route == draggingRoute }
                                                if (from < 0 || from >= localOrder.lastIndex) break
                                                val moved = localOrder[from]
                                                localOrder[from] = localOrder[from + 1]
                                                localOrder[from + 1] = moved
                                                dragOffsetX -= itemWidthPx
                                            }
                                            while (dragOffsetX < -w && draggingRoute != null) {
                                                val from = localOrder.indexOfFirst { it.route == draggingRoute }
                                                if (from <= 0) break
                                                val moved = localOrder[from]
                                                localOrder[from] = localOrder[from - 1]
                                                localOrder[from - 1] = moved
                                                dragOffsetX += itemWidthPx
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggingRoute = null
                                        dragOffsetX = 0f
                                        appearanceViewModel.setNavOrder(localOrder.map { it.route })
                                    },
                                    onDragCancel = {
                                        draggingRoute = null
                                        dragOffsetX = 0f
                                        // 取消 = 回到设置里的顺序
                                        localOrder.clear()
                                        localOrder.addAll(navItems)
                                    }
                                )
                            }
                    )
                }
            }
        }
    ) { innerPadding ->
        // 页面切换：淡入淡出
        NavHost(
            navController = navController,
            startDestination = initialRoute,
            modifier = Modifier.padding(innerPadding),
            // 按"标签在菜单中的相对位置"决定滑动方向：
            //   往右切（目标索引更大）→ 新页从右侧滑入、旧页向左退出
            //   往左切（目标索引更小）→ 新页从左侧滑入、旧页向右退出
            // 这样才符合底部导航的直觉（与旧版左右滑动翻周的语义一致）。
            enterTransition = {
                val to = indexOfRoute(targetState.destination.route)
                val from = indexOfRoute(initialState.destination.route)
                val dir = if (to >= from) 1 else -1
                lastIndex = to
                androidx.compose.animation.fadeIn(pageAnim) +
                    androidx.compose.animation.slideInHorizontally(pageSlide) { w -> dir * w / 10 }
            },
            exitTransition = {
                val to = indexOfRoute(targetState.destination.route)
                val from = indexOfRoute(initialState.destination.route)
                val dir = if (to >= from) 1 else -1
                androidx.compose.animation.fadeOut(tween(180)) +
                    androidx.compose.animation.slideOutHorizontally(tween(220)) { w -> -dir * w / 14 }
            },
            popEnterTransition = {
                val to = indexOfRoute(targetState.destination.route)
                val from = indexOfRoute(initialState.destination.route)
                val dir = if (to >= from) 1 else -1
                androidx.compose.animation.fadeIn(pageAnim) +
                    androidx.compose.animation.slideInHorizontally(pageSlide) { w -> dir * w / 10 }
            },
            popExitTransition = {
                val to = indexOfRoute(targetState.destination.route)
                val from = indexOfRoute(initialState.destination.route)
                val dir = if (to >= from) 1 else -1
                androidx.compose.animation.fadeOut(tween(180)) +
                    androidx.compose.animation.slideOutHorizontally(tween(220)) { w -> -dir * w / 14 }
            }
        ) {
            composable(Screen.Week.route) { PageHost(app) { WeekScreen() } }
            composable(Screen.Today.route) { PageHost(app) { TodayScreen() } }
            composable(Screen.Academic.route) {
                PageHost(app) {
                    AcademicScreen(onOpenSettings = { switchTopLevel(Screen.Settings.route) })
                }
            }
            composable(Screen.Settings.route) {
                PageHost(app) {
                    SettingsScreen(
                        onOpenAppearance = { switchTopLevel(Screen.Appearance.route) }
                    )
                }
            }
            composable(Screen.Appearance.route) {
                PageHost(app) { AppearanceScreen(viewModel = appearanceViewModel) }
            }
        }
    }
    }
}

/**
 * 每个页面的容器。
 *
 * 页面本身（LazyColumn / Column）默认是透明的，切页淡入淡出时新旧两页会在同一帧里同时可见，
 * 于是上一页的内容会"透"到下一页上（表现为两页文字叠在一起）。
 * 这里给每页铺一层底——有背景时透明（让背景透上来），没背景时用主题 surface 兜底。
 */
@Composable
private fun PageHost(
    app: com.gbu.classisland.ui.appearance.AppearanceState,
    content: @Composable () -> Unit
) {
    // 页面不铺自己的底色：背景（或主题 surface）由外层统一铺满整屏一次，
    // 状态栏 / 内容 / 导航栏看到的是同一张底，不会出现三段拼接的割裂感。
    Box(Modifier.fillMaxSize()) { content() }
}
