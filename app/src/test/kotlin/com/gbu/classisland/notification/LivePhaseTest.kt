// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.notification

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 灵动岛阶段自愈的回归测试。
 *
 * 线上问题：候课倒计时在上课开始后没有切到"正在上课"，倒计时一路减成负数。
 * 已发生条件：5 秒进度链被 Doze/OEM 后台限制拖后或中断（或开岛后被重排当成残留撤掉），
 * 到开课时刻没有 tick 去补发上课态。修复后由「开课时刻独立状态切换闹钟 + reconcile 自愈」兜底。
 */
class LivePhaseTest {

    private val start = 1_000_000L
    private val end = start + 45 * 60_000L

    @Test
    fun `候课阶段且未开课时不处理`() {
        assertEquals(
            LiveUpdateNotifier.PhaseFix.NONE,
            LiveUpdateNotifier.decidePhaseFix(start - 60_000L, start, end, LiveUpdateNotifier.PHASE_WAIT)
        )
    }

    @Test
    fun `已开课但还挂着候课倒计时要补发上课态`() {
        // 典型故障现场：倒计时已经变负数，通知标题还停在"即将上课"
        assertEquals(
            LiveUpdateNotifier.PhaseFix.SWITCH_TO_CLASS,
            LiveUpdateNotifier.decidePhaseFix(start + 1_000L, start, end, LiveUpdateNotifier.PHASE_WAIT)
        )
        // 老版本通知没有 phase extra：开课后也按"候课"处理，宁可补发一次
        assertEquals(
            LiveUpdateNotifier.PhaseFix.SWITCH_TO_CLASS,
            LiveUpdateNotifier.decidePhaseFix(start + 30_000L, start, end, null)
        )
    }

    @Test
    fun `已经是上课态时不做多余刷新`() {
        assertEquals(
            LiveUpdateNotifier.PhaseFix.NONE,
            LiveUpdateNotifier.decidePhaseFix(start + 1_000L, start, end, LiveUpdateNotifier.PHASE_CLASS)
        )
    }

    @Test
    fun `下课之后要撤掉`() {
        assertEquals(
            LiveUpdateNotifier.PhaseFix.CANCEL,
            LiveUpdateNotifier.decidePhaseFix(end, start, end, LiveUpdateNotifier.PHASE_CLASS)
        )
        assertEquals(
            LiveUpdateNotifier.PhaseFix.CANCEL,
            LiveUpdateNotifier.decidePhaseFix(end + 60_000L, start, end, LiveUpdateNotifier.PHASE_WAIT)
        )
    }

    @Test
    fun `缺少起止时间时不动`() {
        assertEquals(
            LiveUpdateNotifier.PhaseFix.NONE,
            LiveUpdateNotifier.decidePhaseFix(start + 1_000L, 0L, 0L, LiveUpdateNotifier.PHASE_WAIT)
        )
    }
}
