// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.notification

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gbu.classisland.MainActivity
import com.gbu.classisland.R
import com.gbu.classisland.data.Course
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** 构建并发送通知。 */
object ClassNotifier {

    /**
     * 上课提醒固定通知 ID：同一时刻只保留一条提醒。
     * 新提醒覆盖旧提醒，通知栏不会堆叠出"早就上完的课"。
     */
    private const val NOTIF_ID_REMINDER = 1001
    private const val NOTIF_ID_SYNC = 3000

    /** 课程开始后提醒再保留多久（到点自动收起，避免过期课程长期挂在通知栏）。 */
    private const val REMIND_LINGER_AFTER_START_MS = 5 * 60_000L

    private val dateFmt = DateTimeFormatter.ofPattern("M月d日")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * 提前上课提醒（高优先级 + 声音 + 震动，来自 CHANNEL_REMINDER）。
     *
     * 文案时间一律用数据库里的**真实上课时间** [start]，而不是闹钟触发时刻
     * （旧实现把"提前 X 分钟"的时刻当成上课时间印在通知上，显示的时间比实际早 X 分钟）。
     * 通知会在课程开始 5 分钟后自动消失。
     */
    fun sendClassReminder(context: Context, course: Course, start: LocalDateTime, end: LocalDateTime) {
        val untilStartMs = Duration.between(LocalDateTime.now(), start).toMillis().coerceAtLeast(0L)
        postReminder(
            context = context,
            course = course,
            dateText = start.format(dateFmt),
            startText = start.format(timeFmt),
            timeoutAfterMs = untilStartMs + REMIND_LINGER_AFTER_START_MS
        )
    }

    /** 示例/测试提醒：课程数据可能不在库里（设置页「测试提醒」用），保留 15 秒后自动消失。 */
    fun sendSampleReminder(context: Context, course: Course, dateText: String, startText: String) {
        postReminder(context, course, dateText, startText, 15_000L)
    }

    /** 测试提醒：发一条"上课提醒"（声音 + 震动，无全屏）。 */
    fun sendTestReminder(context: Context) {
        val testCourse = Course(
            name = "测试上课提醒",
            location = "示例教室",
            teacher = "课表小岛",
            dayOfWeek = 1,
            startSection = 1,
            endSection = 2,
            weeks = "1",
            id = -1
        )
        sendSampleReminder(context, testCourse, "示例日期", "08:00")
    }

    /** 同步结果通知。 */
    fun sendSyncResult(context: Context, changed: Boolean, added: Int, removed: Int, modified: Int) {
        if (!changed) return
        val title = "课表已更新"
        val text = buildString {
            if (added > 0) append("新增 $added 门 · ")
            if (removed > 0) append("取消 $removed 门 · ")
            if (modified > 0) append("调整 $modified 门")
            if (isBlank()) append("内容有变化")
        }
        notify(context, NotificationChannels.CHANNEL_SYNC, NOTIF_ID_SYNC) {
            setSmallIcon(R.drawable.ic_stat_class)
            setContentTitle(title)
            setContentText(text.trimEnd(' ', '·'))
            setAutoCancel(true)
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun postReminder(
        context: Context,
        course: Course,
        dateText: String,
        startText: String,
        timeoutAfterMs: Long
    ) {
        val content = buildString {
            append(dateText).append(' ').append(startText).append(" 开始 · ")
            append(course.location.ifBlank { "地点待定" })
        }
        notify(context, NotificationChannels.CHANNEL_REMINDER, NOTIF_ID_REMINDER) {
            setSmallIcon(R.drawable.ic_stat_class)
            setContentTitle("上课提醒：${course.name}")
            setContentText(content)
            setStyle(NotificationCompat.BigTextStyle().bigText(content))
            setAutoCancel(true)
            setPriority(NotificationCompat.PRIORITY_HIGH)
            // 上课后自动收起：通知栏里不留"早已过时"的课程提醒
            setTimeoutAfter(timeoutAfterMs.coerceAtLeast(1_000L))
        }
    }

    private inline fun notify(
        context: Context,
        channel: String,
        id: Int,
        build: NotificationCompat.Builder.() -> Unit
    ) {
        // Android 13+ 未授权通知权限时 notify 会抛 SecurityException：提醒链路不能因此崩溃
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val builder = NotificationCompat.Builder(context, channel)
            .setContentIntent(launchIntent(context))
            .apply(build)
        runCatching { nm.notify(id, builder.build()) }
    }

    private fun launchIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
