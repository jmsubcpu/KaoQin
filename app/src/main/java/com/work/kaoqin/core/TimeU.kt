package com.work.kaoqin.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

object TimeU {

    fun hm(minutes: Int): String {
        val m = ((minutes % 1440) + 1440) % 1440
        return String.format(Locale.CHINA, "%02d:%02d", m / 60, m % 60)
    }

    fun hmOfDay(timeMillis: Long): String {
        val t = Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()).toLocalTime()
        return String.format(Locale.CHINA, "%02d:%02d", t.hour, t.minute)
    }

    fun weekCn(d: LocalDate): String = "周" + "一二三四五六日"[d.dayOfWeek.value - 1]

    fun mdCn(d: LocalDate): String = "${d.monthValue}月${d.dayOfMonth}日"

    fun mdWeekCn(d: LocalDate): String = "${mdCn(d)} ${weekCn(d)}"

    fun durationCn(minutes: Int): String {
        if (minutes < 60) return "${minutes} 分钟"
        val h = minutes / 60
        val m = minutes % 60
        return if (m == 0) "${h} 小时" else "${h} 小时 ${m} 分"
    }

    fun offsetCn(ms: Long): String {
        val totalMin = Math.abs(ms) / 60000L
        if (totalMin < 1L) return "不到 1 分钟"
        val days = totalMin / 1440
        val hours = (totalMin % 1440) / 60
        val mins = totalMin % 60
        return buildString {
            if (days > 0) append("${days} 天 ")
            if (hours > 0) append("${hours} 小时 ")
            if (mins > 0 && days == 0L) append("${mins} 分钟")
        }.trim()
    }

    /** 把日期与某打卡点的分钟数换算为具体时刻；下班时间早于/等于上班时间时视为次日。 */
    fun slotDateTime(date: LocalDate, times: List<Int>, slot: Int): LocalDateTime {
        val m = times.getOrElse(slot) { 0 }
        var dt = date.atStartOfDay().plusMinutes(m.toLong())
        if (slot % 2 == 1) {
            val inM = times.getOrElse(slot - 1) { 0 }
            if (m <= inM) dt = dt.plusDays(1)
        }
        return dt
    }

    fun slotMillis(date: LocalDate, times: List<Int>, slot: Int): Long =
        slotDateTime(date, times, slot).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun isCrossDay(times: List<Int>, slot: Int): Boolean {
        if (slot % 2 != 1) return false
        return times.getOrElse(slot) { 0 } <= times.getOrElse(slot - 1) { 0 }
    }

    /** 时段的应上下班文字，如 "08:30 – 12:00" 或 "20:00 – 次日 08:00"。 */
    fun segScheduleCn(times: List<Int>, seg: Int): String {
        val inSlot = seg * 2
        val outSlot = inSlot + 1
        val out = hm(times.getOrElse(outSlot) { 0 })
        return "应 ${hm(times.getOrElse(inSlot) { 0 })} – " + (if (isCrossDay(times, outSlot)) "次日 $out" else out)
    }

    /** 班次的全部时间摘要，如 "08:30–12:00 · 14:00–18:00"。 */
    fun timesSummary(shift: ShiftType, times: List<Int>): String {
        val parts = ArrayList<String>()
        val segCount = times.size / 2
        for (seg in 0 until segCount) {
            val inSlot = seg * 2
            val outSlot = inSlot + 1
            val out = if (isCrossDay(times, outSlot)) "次日${hm(times.getOrElse(outSlot) { 0 })}" else hm(times.getOrElse(outSlot) { 0 })
            parts.add("${hm(times.getOrElse(inSlot) { 0 })}–$out")
        }
        return parts.joinToString(" · ")
    }

    /** 某个打卡点在 UI 中的应打时间文字（长夜班下班带“次日”）。 */
    fun slotTimeLabel(times: List<Int>, slot: Int): String {
        val t = hm(times.getOrElse(slot) { 0 })
        return if (isCrossDay(times, slot)) "次日 $t" else t
    }

    fun nowLocalTime(): LocalTime = LocalTime.now()
}