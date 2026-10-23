// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gbu.classisland.data.AppDatabase
import com.gbu.classisland.data.Course
import com.gbu.classisland.data.calendar.AcademicCalendar
import com.gbu.classisland.data.settings.SettingsRepository
import com.gbu.classisland.notification.ClassNotifier
import com.gbu.classisland.notification.LiveUpdateNotifier
import com.gbu.classisland.util.TimetableEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 上课提醒 + 灵动岛调度。
 *
 * - 上课提醒：找到最近的"上课时间 - 提前分钟"闹钟，AlarmManager 精确触发 →
 *   发一条高优先级通知（声音 + 震动，由提醒频道保证）。每次触发后自动重排下一个。
 * - 灵动岛：为最近一节课调用 [LiveUpdateNotifier.startIsland]，上课前候课
 *   倒计时、上课中进度条，提升为状态栏胶囊。
 *
 * 防"幽灵提醒"三原则（见 [reschedule] / [planNext] / [handleReminder]）：
 * 1. 排程时逐日算周次——跨周那天必须用那一天的教学周，否则会排上"单双周/短学期"里根本不上课的日子；
 * 2. 排不出下一节时**必须撤掉旧闹钟**——课程被取消/学期结束后，系统里不能留一个过期闹钟；
 * 3. 触发时二次校验——闹钟只是"提醒该看一眼"，是否发通知以数据库当前课表 + 当前时间重新判定，
 *    迟到的闹钟（Doze 延误 / 无精确闹钟权限 / 手改系统时间）绝不弹过期课程。
 */
object ReminderScheduler {

    const val ACTION_REMIND = "com.gbu.classisland.ACTION_CLASS_REMINDER"

    const val EXTRA_COURSE = "course"
    const val EXTRA_START = "start"
    const val EXTRA_DATE = "date"
    /** 上课时间（epoch ms）：闹钟触发后据此判断"这是不是今天该上的课、是不是迟到的旧闹钟"。 */
    const val EXTRA_START_AT = "start_at"
    const val EXTRA_COURSE_ID = "course_id"
    const val EXTRA_EXTERNAL_ID = "external_id"
    /** 设置页「测试提醒」：跳过课表校验，直接发一条示例通知。 */
    const val EXTRA_TEST = "test"

    /** 提醒闹钟请求码：全局只有一个，重排即替换，系统里不会堆积多条提醒。 */
    private const val REMIND_RC = 0

    /** 往前看多少天找下一节课：覆盖国庆/春假这类长假，再远就没意义了。 */
    private const val HORIZON_DAYS = 30

    /** 迟到容差：闹钟比计划晚了几分钟、但课还没开始时，仍然照常提醒。 */
    private const val LATE_TOLERANCE_MINUTES = 5L

    private val dateFmt = DateTimeFormatter.ofPattern("M月d日")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val json = Json { ignoreUnknownKeys = true }

    /** 一次待触发的上课提醒（纯数据，便于单元测试）。 */
    data class PlannedReminder(
        val course: Course,
        /** 真正上课时间（通知文案用它，不是提醒触发时间）。 */
        val start: LocalDateTime,
        /** 闹钟触发时间 = 上课时间 - 提前分钟。 */
        val trigger: LocalDateTime
    )

    /**
     * 计算下一次该响的上课提醒；纯函数（只依赖课表 + 校历 + 当前时间）。
     *
     * 逐日计算教学周：跨周（如周日晚上排到下周一）必须用**那一天**的周次去匹配 weeks，
     * 否则单双周 / 短学期课程会在不该上课的日子被提醒。
     */
    fun planNext(
        courses: List<Course>,
        termStart: LocalDate,
        now: LocalDateTime,
        remindMinutes: Int,
        horizonDays: Int = HORIZON_DAYS
    ): PlannedReminder? {
        var best: PlannedReminder? = null
        for (dayOffset in 0..horizonDays) {
            val date = now.toLocalDate().plusDays(dayOffset.toLong())
            // 校历节假日/停课日：当天无课，不提醒、不开灵动岛
            if (AcademicCalendar.isHoliday(date)) continue
            val week = TimetableEngine.currentWeek(termStart, date)
            if (week <= 0) continue // 还没开学
            for (c in TimetableEngine.coursesOn(courses, date, week)) {
                val (start, _) = TimetableEngine.sessionTimes(c, date) ?: continue
                val trigger = start.minusMinutes(remindMinutes.toLong())
                if (!trigger.isAfter(now)) continue
                if (best == null || trigger.isBefore(best.trigger)) {
                    best = PlannedReminder(c, start, trigger)
                }
            }
        }
        return best
    }

    /**
     * 由上层（同步完成 / 开机 / 设置变更 / 提醒触发 / 上一节课结束 / App 启动）调用：重排下一个上课提醒。
     * 这里刻意**不**开岛——否则用户手动「关闭」掉的岛会在每次同步 / 设置变更后弹回来。
     * 开岛只发生在「提醒触发」与「上一节课结束」两处（见 [startIslandIfIdle]）。
     */
    suspend fun reschedule(context: Context) {
        val db = AppDatabase.get(context)
        val s = SettingsRepository(context).settings.first()
        if (!s.islandEnabled) LiveUpdateNotifier.cancel(context) // 关掉岛开关时清掉已有岛
        // 顺手清理幽灵 tick 闹钟：岛没在显示时，任何排队中的 tick 都是历史版本留下的残留。
        // （旧版把灵动岛做成独立 kickoff 闹钟，升级后该闹钟会在系统里活下来。）
        if (!LiveUpdateNotifier.isActive(context)) LiveUpdateNotifier.cancelPendingTick(context)
        // 自愈：岛上可能还挂着"候课倒计时"但已经开课（5 秒进度链被 Doze/OEM 后台限制拖后或中断时会出现），
        // 这里按真实时间补发"正在上课"，必要时直接撤掉过期岛。
        LiveUpdateNotifier.reconcile(context)

        val alarm = context.getSystemService(AlarmManager::class.java)
        // 先撤掉旧提醒：下面若排不出下一节（课被取消 / 学期结束 / 未设置开学日期），
        // 系统里不能留下一个针对"早已过时课程"的闹钟——它会在错误的时间响。
        cancelReminder(context, alarm)

        val courses = db.courseDao().getBySemester(s.currentSemesterId)
        if (courses.isEmpty()) return // 没有课：旧闹钟已在上面撤掉
        val termStart = runCatching { LocalDate.parse(s.termStartDate) }.getOrNull() ?: return
        scheduleNext(context, courses, termStart, s.remindBeforeMinutes)
    }

    /**
     * 灵动岛开岛（仅在空闲时）：为「正在上课」或「已进入开课前 lead 分钟窗口」的课程开岛。
     *
     * 由「提前提醒触发」与「上一节课结束」驱动，因此不再需要独立的 kickoff 闹钟——
     * 之前 kickoff 与提醒共用请求码，提醒触发的重排会把尚未触发的 kickoff 顶掉，
     * 这正是「到点只弹通知、灵动岛永不出现」的根因。
     */
    suspend fun startIslandIfIdle(context: Context) {
        val db = AppDatabase.get(context)
        val s = SettingsRepository(context).settings.first()
        if (!s.islandEnabled) { LiveUpdateNotifier.cancel(context); return }
        // 先把可能停在过期阶段的岛修正掉，避免 isActive() 把本节课的岛挡在门外
        LiveUpdateNotifier.reconcile(context)
        if (LiveUpdateNotifier.isActive(context)) return
        val courses = db.courseDao().getBySemester(s.currentSemesterId)
        if (courses.isEmpty() || s.termStartDate.isBlank()) return
        val termStart = runCatching { LocalDate.parse(s.termStartDate) }.getOrNull() ?: return
        val now = LocalDateTime.now()
        val week = TimetableEngine.currentWeek(termStart, now.toLocalDate())
        if (week <= 0) return
        val date = now.toLocalDate()
        if (AcademicCalendar.isHoliday(date)) return
        val sessions = TimetableEngine.coursesOn(courses, date, week)
            .mapNotNull { c -> TimetableEngine.sessionTimes(c, date)?.let { (st, en) -> Triple(c, st, en) } }
            .sortedBy { it.second }
        val lead = s.remindBeforeMinutes.toLong()
        // 优先"正在上课"的那节；否则取已进入"开课前 lead 分钟"窗口的下一节
        val target = sessions.firstOrNull { now >= it.second && now < it.third }
            ?: sessions.firstOrNull { it.second > now && !now.isBefore(it.second.minusMinutes(lead)) }
            ?: return
        LiveUpdateNotifier.startIsland(
            context, target.first.name, target.first.location, target.first.teacher,
            target.second, target.third, now
        )
    }

    /** 精确闹钟是否可用（Android 12+ 需 SCHEDULE_EXACT_ALARM 授权）。 */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarm = context.getSystemService(AlarmManager::class.java)
        return alarm.canScheduleExactAlarms()
    }

    /** 按 [planNext] 的结果设置唯一一条提醒闹钟（排不出下一节时不设置）。 */
    fun scheduleNext(
        context: Context,
        courses: List<Course>,
        termStart: LocalDate,
        remindMinutes: Int
    ) {
        val plan = planNext(courses, termStart, LocalDateTime.now(), remindMinutes) ?: return
        val alarm = context.getSystemService(AlarmManager::class.java)
        val atEpoch = plan.trigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // 上课提醒闹钟 → 广播接收器（发"提前 X 分钟"通知，声音+震动）。
        // 灵动岛不在这里排——提醒触发时由接收器调用 startIslandIfIdle 自愈开岛，
        // 避免"重排下一节课"把当前课正在跑的进度链顶掉。
        val pi = reminderPendingIntent(context, plan)
        try {
            if (canScheduleExact(context)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpoch, pi)
            } else {
                // 无精确闹钟权限时用 setAndAllowWhileIdle（至少能在 Doze 里排队），
                // 触发时 handleReminder 还会按真实时间二次校验，迟到太久就不提醒。
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpoch, pi)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atEpoch, pi)
        }
    }

    /** 撤掉系统中可能残留的提醒闹钟（PendingIntent 身份 = 组件 + action + 请求码，与 extras 无关）。 */
    private fun cancelReminder(context: Context, alarm: AlarmManager) {
        alarm.cancel(cancelPendingIntent(context))
    }

    private fun cancelPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REMIND_RC,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_IMMUTABLE
        )

    private fun reminderPendingIntent(
        context: Context,
        plan: PlannedReminder
    ): PendingIntent {
        val startEpoch = plan.start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_START_AT, startEpoch)
            .putExtra(EXTRA_COURSE_ID, plan.course.id)
            .putExtra(EXTRA_EXTERNAL_ID, plan.course.externalId)
            // 下面两个文本仅作调试/兼容用；真正发通知时以数据库课表为准
            .putExtra(EXTRA_DATE, plan.start.format(dateFmt))
            .putExtra(EXTRA_START, plan.start.format(timeFmt))
        return PendingIntent.getBroadcast(
            context, REMIND_RC, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /**
     * 提前提醒触发时二次校验（拦截迟到 / 过期 / 残留闹钟）。
     *
     * 闹钟可能因为 Doze、没有精确闹钟权限、手改系统时间、课程被重新同步等原因在"错误的时刻"响起。
     * 所以这里不信闹钟里的旧快照，而是回到数据库按**今天 + 今天的教学周**重新定位这节课：
     *  - 闹钟对应的课不是今天的 → 丢弃（旧闹钟 / 时区漂移）；
     *  - 课已不存在 / 今天这周没有这门课 → 丢弃（课程取消、换学期、单双周）；
     *  - 课已经开始 → 丢弃（迟到闹钟不该弹"早就在上/已经上完"的提醒）；
     *  - 距开课还很久 → 丢弃（残留闹钟）；
     *  - 其余情况用数据库里的真实开始时间发提醒。
     */
    private suspend fun handleReminder(context: Context, intent: Intent) {
        // 设置页「测试提醒」：课程不在库里，直接发示例通知（用于验证铃声/震动链路）
        if (intent.getBooleanExtra(EXTRA_TEST, false)) {
            val course = intent.getStringExtra(EXTRA_COURSE)
                ?.let { runCatching { json.decodeFromString<Course>(it) }.getOrNull() } ?: return
            ClassNotifier.sendSampleReminder(
                context, course,
                intent.getStringExtra(EXTRA_DATE).orEmpty(),
                intent.getStringExtra(EXTRA_START).orEmpty()
            )
            return
        }

        val now = LocalDateTime.now()
        val date = now.toLocalDate()
        val startAtMs = intent.getLongExtra(EXTRA_START_AT, 0L)
        // 老版本排下的闹钟没有新字段：直接丢弃，交给本次重排（reschedule 会用新逻辑重排）
        if (startAtMs <= 0L) return
        val plannedStart = Instant.ofEpochMilli(startAtMs).atZone(ZoneId.systemDefault()).toLocalDateTime()
        if (plannedStart.toLocalDate() != date) return // 不是今天该上的课：迟到的旧闹钟

        val s = SettingsRepository(context).settings.first()
        val termStart = runCatching { LocalDate.parse(s.termStartDate) }.getOrNull() ?: return
        if (AcademicCalendar.isHoliday(date)) return
        val week = TimetableEngine.currentWeek(termStart, date)
        if (week <= 0) return

        val courses = AppDatabase.get(context).courseDao().getBySemester(s.currentSemesterId)
        if (courses.isEmpty()) return
        val courseId = intent.getLongExtra(EXTRA_COURSE_ID, -1L)
        val externalId = intent.getStringExtra(EXTRA_EXTERNAL_ID).orEmpty()
        // 闹钟里的课程只是旧快照：以数据库当前课表为准重新定位这节课
        val course = courses.firstOrNull { it.id == courseId }
            ?: courses.firstOrNull {
                externalId.isNotBlank() && it.externalId == externalId &&
                    it.dayOfWeek == date.dayOfWeek.value
            }
            ?: return // 课程已取消 / 换了学期 → 不发提醒
        // 那一天（那一周）到底有没有这节课：拦截"上周排下、这周本不该上课"的旧闹钟
        if (TimetableEngine.coursesOn(courses, date, week).none { it.id == course.id }) return
        val (start, end) = TimetableEngine.sessionTimes(course, date) ?: return

        // 迟到的闹钟：课已开始就不再提醒（灵动岛会负责"正在上课"的展示）
        if (!now.isBefore(start)) return
        // 距离开课还很久：不是这次该发的提醒
        if (now.isBefore(start.minusMinutes(s.remindBeforeMinutes.toLong() + LATE_TOLERANCE_MINUTES))) return

        ClassNotifier.sendClassReminder(context, course, start, end)
    }

    /** 提醒 + 灵动岛 tick 接收器：发提前提醒通知；刷新灵动岛进度；并自动重排。 */
    class ReminderReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                LiveUpdateNotifier.ACTION_CLOSE -> {
                    // 「关闭」：取消灵动岛通知并终止 tick 链
                    LiveUpdateNotifier.cancel(context)
                    return
                }
                LiveUpdateNotifier.ACTION_TICK -> {
                    // 灵动岛进度 tick；返回 true 表示本节课已下课
                    val ended = LiveUpdateNotifier.onTick(
                        context,
                        intent.getStringExtra(LiveUpdateNotifier.EXTRA_NAME) ?: return,
                        intent.getStringExtra(LiveUpdateNotifier.EXTRA_ROOM).orEmpty(),
                        intent.getStringExtra(LiveUpdateNotifier.EXTRA_TEACHER).orEmpty(),
                        intent.getLongExtra(LiveUpdateNotifier.EXTRA_START, 0L),
                        intent.getLongExtra(LiveUpdateNotifier.EXTRA_END, 0L),
                        intent.getLongExtra(LiveUpdateNotifier.EXTRA_ANCHOR, 0L),
                        intent.getIntExtra(LiveUpdateNotifier.EXTRA_SCALE, 1),
                        intent.getLongExtra(LiveUpdateNotifier.EXTRA_WAIT_START, 0L),
                    )
                    if (!ended) return
                    // 下课：清掉岛，并立即接上下一节课（若已进入候课窗口，则无缝续上进度/倒计时）
                    LiveUpdateNotifier.cancel(context)
                    val handoff = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            // 先重排（会清理幽灵 tick），再开岛：顺序反了会把刚开好的进度链当成残留撤掉
                            reschedule(context)
                            // 无缝接上下一节课（若已进入候课窗口）
                            startIslandIfIdle(context)
                        } finally { handoff.finish() }
                    }
                    return
                }
                ACTION_REMIND -> { /* 提前提醒通知，见下 */ }
                else -> return
            }

            val result = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    handleReminder(context, intent)
                    // 先重排提醒并清理残留 tick，再开岛：
                    // reschedule() 里有「岛没在显示就撤掉排队 tick」的清理，如果先开岛、后重排，
                    // 又碰上 getActiveNotifications() 还没反映刚发出的通知，就会把刚建好的进度链
                    // 整条撤掉 —— 岛停在候课态、倒计时一路减成负数。所以开岛必须放最后。
                    reschedule(context)
                    // 灵动岛：提醒触发即开岛（空闲时）
                    startIslandIfIdle(context)
                } finally {
                    result.finish()
                }
            }
        }
    }
}
