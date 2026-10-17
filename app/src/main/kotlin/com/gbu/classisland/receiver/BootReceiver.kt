// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gbu.classisland.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 设备重启 / 应用更新 / 手改系统时间或时区后：重排上课提醒并刷新"当前/下一节课"。
 *
 * 提醒闹钟是 RTC（绝对毫秒）闹钟：
 *  - 重启后系统会清空所有闹钟 → 必须重排；
 *  - 手改系统时间 / 切换时区后，原来那批"绝对时刻"会漂到错误的时间点 → 也要重排，
 *    否则会出现"半夜响一次 / 提醒早已上完的课"。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Unit
            else -> return
        }

        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderScheduler.reschedule(context)
            } finally {
                result.finish()
            }
        }
    }
}
