// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.SettingsRepository
import com.gbu.classisland.navigation.AppNavHost
import com.gbu.classisland.ui.appearance.AppearanceBackground
import com.gbu.classisland.ui.appearance.ProvideAppearance
import com.gbu.classisland.ui.appearance.rememberAppearance
import com.gbu.classisland.reminder.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.gbu.classisland.ui.screens.AddressSetupScreen
import com.gbu.classisland.ui.screens.OnboardingScreen
import com.gbu.classisland.ui.theme.ClassIslandTheme
import com.gbu.classisland.update.UpdateManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 打开 App 就自愈一次提醒排程：修复 Doze / 无精确闹钟权限 / 时区变更 / 被 OEM 杀掉后
        // 留下的"过期或缺失"闹钟（只重排下一个，不会弹通知）。
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { ReminderScheduler.reschedule(this@MainActivity) }
        }
        setContent {
            val appearanceRepo = remember { AppearanceRepository(SettingsRepository(this)) }
            val systemDark = isSystemInDarkTheme()
            val appearance = rememberAppearance(appearanceRepo, systemDark)
            // 顶部状态栏 / 底部系统导航条融入 app：透明背景 + 图标明暗跟随外观，
            // 否则纯黑模式下会有一块系统灰、和 app 割裂。
            androidx.compose.runtime.SideEffect {
                val window = this@MainActivity.window
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val controller = androidx.core.view.WindowCompat.getInsetsController(
                    window, window.decorView
                )
                controller.isAppearanceLightStatusBars = !appearance.dark
                controller.isAppearanceLightNavigationBars = !appearance.dark
            }
            ProvideAppearance(appearance) {
                ClassIslandTheme(
                    darkTheme = appearance.dark,
                    palette = appearance.palette,
                    dynamicColor = appearance.settings.paletteDynamic
                ) {
                    // 背景不在这里铺：由 AppNavHost 的每一页自己画（见 PageHost），
                    // 这样切页时不会出现"旧页透过新页"的叠字问题。
                    FirstRunGateAndNav()
                }
            }
        }
    }
}

/**
 * 首次进入：显示全屏新手引导（登录 + 权限设置），完成/跳过后进入主页。
 */
@Composable
private fun FirstRunGateAndNav() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("first_run", Context.MODE_PRIVATE)
    }
    var guided by remember { mutableStateOf(prefs.getBoolean("guided", false)) }
    val scope = rememberCoroutineScope()
    // 更新用户升级后首次打开：地址未配置且未引导过 → 显示专门引导页
    var showAddressSetup by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (guided && !prefs.getBoolean("address_setup_shown", false)) {
            val repo = com.gbu.classisland.data.settings.SettingsRepository(context)
            val s = repo.settings.first()
            if (s.eduBaseUrl.isBlank() || s.eduAuthBaseUrl.isBlank()) {
                showAddressSetup = true
            }
        }
    }

    // 启动自动检查更新（受 6 小时间隔限制，完成新手引导后才检查）
    var updateInfo by remember { mutableStateOf<UpdateManager.UpdateInfo?>(null) }
    var updateDownloading by remember { mutableStateOf(false) }
    // 等待授权"安装未知来源应用"后继续的更新
    var pendingUpdate by remember { mutableStateOf<UpdateManager.UpdateInfo?>(null) }
    LaunchedEffect(guided) {
        if (guided && UpdateManager.shouldAutoCheck(context)) {
            val info = UpdateManager.checkLatest(context)
            if (info != null && info.versionCode > UpdateManager.localVersionCode(context)) {
                updateInfo = info
            }
        }
    }

    // 下载（本地同版本 APK 直接复用，不重复下载）→ 拉起安装器
    val runUpdate: suspend (android.content.Context, UpdateManager.UpdateInfo) -> Unit = { ctx, info ->
        updateDownloading = true
        runCatching {
            val file = withContext(Dispatchers.IO) { UpdateManager.downloadedApk(ctx, info.versionCode) }
                ?: UpdateManager.download(ctx, info) { }
            if (!UpdateManager.install(ctx, file)) {
                pendingUpdate = info
                UpdateManager.openInstallPermissionSettings(ctx)
            }
        }
        updateDownloading = false
    }

    // 从"安装未知来源应用"设置页返回后自动续装（权限状态及时刷新）
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val pending = pendingUpdate
                if (pending != null) {
                    pendingUpdate = null
                    if (UpdateManager.canInstall(context)) {
                        scope.launch { runUpdate(context, pending) }
                    } else {
                        // 用户仍未授权：弹回更新对话框，避免丢失入口
                        updateInfo = pending
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 发现新版本弹窗
    updateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { updateInfo = null },
            title = { Text("发现新版本 ${info.versionName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (info.changelog.isBlank()) "有可用更新，是否立即更新？" else info.changelog,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (updateDownloading) {
                        Text(
                            "正在下载新版本…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    updateInfo = null
                    // 先检查"安装未知来源应用"权限：未授权先跳设置页，避免白下载
                    if (!UpdateManager.canInstall(context)) {
                        pendingUpdate = info
                        UpdateManager.openInstallPermissionSettings(context)
                    } else {
                        scope.launch { runUpdate(context, info) }
                    }
                }) { Text("立即更新") }
            },
            dismissButton = {
                TextButton(onClick = { updateInfo = null }) { Text("稍后") }
            }
        )
    }

    if (!guided) {
        OnboardingScreen(
            onFinished = {
                prefs.edit().putBoolean("guided", true).apply()
                guided = true
            }
        )
    } else if (showAddressSetup) {
        // 更新用户升级后首次打开：专门引导填写统一认证 + 教务地址（可跳过，稍后在设置页填）
        AddressSetupScreen(
            initialAuthUrl = "",
            initialEduUrl = "",
            onSave = { authUrl, eduUrl ->
                val repo = com.gbu.classisland.data.settings.SettingsRepository(context)
                scope.launch {
                    repo.setEduAuthBaseUrl(authUrl)
                    repo.setEduBaseUrl(eduUrl)
                }
                prefs.edit().putBoolean("address_setup_shown", true).apply()
                showAddressSetup = false
            },
            onSkip = {
                prefs.edit().putBoolean("address_setup_shown", true).apply()
                showAddressSetup = false
            }
        )
    } else {
        // 启动默认页来自外观设置。
        // 不能"等数据到了再建 NavHost"——那会让首帧空白、且设置到达时重建整个导航图，
        // 造成两套页面短暂同时存在。这里直接用缓存值（进程内首次为默认值）建图，
        // 启动页只在冷启动时决定一次，后续在设置里改"默认进入"只影响下次启动，正合需求。
        val startRoute = remember { AppearanceStartRoute.readOnce(context) }
        // 把 DataStore 里的权威值同步到镜像，避免镜像与真实设置长期不一致
        LaunchedEffect(Unit) {
            val real = AppearanceRepository(SettingsRepository(context)).appearance.first().startRoute
            AppearanceStartRoute.write(context, real)
        }
        AppNavHost(initialRoute = startRoute)
    }
}

/**
 * 冷启动时同步读取一次"默认进入的界面"。
 *
 * 用普通 SharedPreferences 镜像而不是 DataStore：DataStore 只能异步读，拿不到同步初值，
 * 会导致启动页第一次总是落到周课表。外观设置每次改动后同步写一份到这里。
 */
internal object AppearanceStartRoute {
    private const val PREFS = "appearance_boot"
    private const val KEY = "start_route"

    fun readOnce(context: android.content.Context): String =
        com.gbu.classisland.data.settings.normalizeStartRoute(
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(KEY, "week")
        )

    fun write(context: android.content.Context, route: String) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY, com.gbu.classisland.data.settings.normalizeStartRoute(route)).apply()
    }
}
