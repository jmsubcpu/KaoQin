package com.work.kaoqin.core

import com.work.kaoqin.data.DayMeta
import com.work.kaoqin.data.Prefs
import com.work.kaoqin.data.Punch
import com.work.kaoqin.data.Repo
import java.time.LocalDate
import java.time.YearMonth

object Status {
    const val NORMAL = "NORMAL"               // 正常 / 全勤
    const val LATE = "LATE"                   // 迟到
    const val EARLY = "EARLY"                 // 早退
    const val LATE_EARLY = "LATE_EARLY"       // 迟到 + 早退
    const val MISSING = "MISSING"             // 时段缺卡（计缺勤半天）
    const val ABSENT = "ABSENT"               // 时段完全没打卡（计缺勤：行政班半天、全天班 1 天）
    const val EXPLAINED = "EXPLAINED"         // 已说明（整天）
    const val ABSENT_FULL = "ABSENT_FULL"     // 日状态：缺勤 1 天
    const val ABSENT_HALF = "ABSENT_HALF"     // 日状态：缺勤半天
    const val EXPLAINED_HALF = "EXPLAINED_HALF" // 日状态：已说明半天
    const val PENDING = "PENDING"             // 待打卡
    const val ONGOING = "ONGOING"             // 进行中
    const val REST = "REST"                   // 休息
    const val REST_WORK = "REST_WORK"         // 休息日加班
    const val FUTURE = "FUTURE"               // 未到
}

data class SegmentResult(
    val segment: Int,
    val name: String,
    val inSlot: Int,
    val outSlot: Int,
    val schedIn: Int,
    val schedOut: Int,
    val inTime: Long?,
    val outTime: Long?,
    val status: String,
    val statusLabel: String,
    val lateMin: Int,
    val earlyMin: Int,
    val workMin: Int,
    val liveMin: Int,
    val overtimeMin: Int,
    val reason: String?,
    val note: String?
) {
    val lateFlag: Boolean get() = status == Status.LATE || status == Status.LATE_EARLY
    val earlyFlag: Boolean get() = status == Status.EARLY || status == Status.LATE_EARLY
}

data class DayResult(
    val date: String,
    val localDate: LocalDate,
    val shift: ShiftType,
    /** 班次显示名称（自定义班次时为自定义名称） */
    val shiftName: String,
    /** 各打卡点的显示名称（按 slot 索引） */
    val slotNames: List<String>,
    /** 各时段名称（行政班 / 4 次自定义班次为上午段、下午段；2 次的为全天或夜班） */
    val segmentNames: List<String>,
    val season: Season,
    val times: List<Int>,
    val meta: DayMeta,
    val workday: WorkdayInfo,
    val punches: List<Punch>,
    val segments: List<SegmentResult>,
    val totalWorkMin: Int,
    val totalOvertimeMin: Int,
    /** 已满勤的半天数：0~2，2 = 当日全勤 */
    val satisfiedHalf: Int,
    /** 缺勤的半天数（只对过去的工作日计算，0~2） */
    val absentHalf: Int,
    /** 已填写说明的半天数（0~2） */
    val explainedHalf: Int,
    val dayStatus: String,
    val dayLabel: String,
    val isToday: Boolean,
    val isFuture: Boolean
)

data class MonthSummary(
    val monthWorkdays: Int,
    val elapsedWorkdays: Int,
    /** 出勤的半天数（满勤的半天，整天=2） */
    val attendedHalfDays: Int,
    /** 全勤（上满 2 个半天）的天数 */
    val fullAttendanceDays: Int,
    /** 未说明的缺勤半天数（合计） */
    val absentHalfDays: Int,
    /** 未说明的整天缺勤天数（当天缺 2 个半天） */
    val absentWholeDays: Int,
    /** 单独缺半天（当天只缺 1 个半天）的天数，不合并成整天 */
    val absentHalfUnits: Int,
    /** 已说明的半天数 */
    val explainedHalfDays: Int,
    /** 全天说明的天数（当天两个半天都已说明 / 单段班次说明） */
    val explainedWholeDays: Int,
    /** 单独半天说明的天数（当天只有 1 个半天说明） */
    val explainedHalfUnits: Int,
    val totalWorkMin: Int,
    val totalOvertimeMin: Int,
    /** 迟到的天数（同一天多个时段迟到只算 1 天） */
    val lateDays: Int,
    /** 早退的天数 */
    val earlyDays: Int,
    val lateCount: Int,
    val lateMin: Int,
    val earlyCount: Int,
    val earlyMin: Int
)

data class MonthData(val summary: MonthSummary, val days: List<DayResult>)

object AttendanceCalc {

    /** 取某天的考勤快照；没有则按当前“默认班次 + 当前季节时间”生成并保存。 */
    fun ensureMeta(dateStr: String, repo: Repo, prefs: Prefs): DayMeta {
        repo.getDayMeta(dateStr)?.let { return it }
        val season = prefs.season
        val shift = prefs.defaultShift
        val meta = DayMeta(dateStr, shift, season, prefs.getTimes(season, shift))
        repo.saveDayMeta(meta)
        return meta
    }

    /**
     * 当前打卡归属日：长夜班在次日早上下班前，仍归属前一天。
     */
    fun currentAttendanceDate(prefs: Prefs, repo: Repo, now: Long = System.currentTimeMillis()): LocalDate {
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        var yMeta = repo.getDayMeta(yesterday.toString())
        if (yMeta == null) {
            val defShift = prefs.defaultShift
            val s = prefs.season
            val defTimes = prefs.getTimes(s, defShift)
            if (isCrossDayShift(defTimes)) {
                yMeta = DayMeta(yesterday.toString(), defShift, s, defTimes)
            }
        }
        if (yMeta != null && isCrossDayShift(yMeta.times)) {
            val inAt = TimeU.slotMillis(yesterday, yMeta.times, 0)
            val outAt = TimeU.slotMillis(yesterday, yMeta.times, yMeta.times.size - 1)
            if (now >= inAt - 3 * 3600_000L && now < outAt + 3600_000L) return yesterday
        }
        return today
    }

    /** 这个班次的最后一个下班打卡点是否属于次日（跨天班次，如下班时间不晚于上班时间）。 */
    fun isCrossDayShift(times: List<Int>): Boolean {
        if (times.size < 2 || times.size % 2 != 0) return false
        return TimeU.isCrossDay(times, times.size - 1)
    }

    fun dayResult(
        dateStr: String,
        repo: Repo,
        prefs: Prefs,
        now: Long = System.currentTimeMillis(),
        persistMeta: Boolean = false
    ): DayResult {
        val date = LocalDate.parse(dateStr)
        val today = LocalDate.now()
        val isToday = date == today
        val isFuture = date.isAfter(today)

        val stored = repo.getDayMeta(dateStr)
        val meta: DayMeta = stored ?: DayMeta(
            dateStr, prefs.defaultShift, prefs.season, prefs.getTimes(prefs.season, prefs.defaultShift)
        )
        if (stored == null && persistMeta && !isFuture) repo.saveDayMeta(meta)

        val shift = meta.shift
        val times = meta.times
        val slotCount = times.size.coerceAtLeast(2)
        val segCount = (slotCount / 2).coerceAtLeast(1)
        val shiftName = prefs.shiftNameOf(shift)
        val slotNames = (0 until slotCount).map { prefs.slotNameOf(shift, it) }
        val segmentNames = if (shift == ShiftType.CUSTOM) {
            if (segCount >= 2) listOf("上午段", "下午段") else listOf("全天")
        } else (0 until segCount).map { prefs.segmentNameOf(shift, it) }
        val punches = repo.getPunches(dateStr)
        val absences = repo.getAbsences(dateStr)
        val wd = HolidayManager.workdayInfo(date, prefs, repo)
        val graceLate = prefs.lateGrace * 60_000L
        val graceEarly = prefs.earlyGrace * 60_000L
        // 两个时段（行政班 / 4 次打卡自定义班次）：每段算 1 个半天；单段班次（长白/长夜/2 次自定义）：整段算 2 个半天
        val twoSeg = segCount >= 2
        val unitMax = if (twoSeg) 1 else 2

        val segs = ArrayList<SegmentResult>()
        var totalWork = 0
        var totalOt = 0
        var satisfiedHalf = 0
        var explainedHalfRaw = 0

        for (seg in 0 until segCount) {
            val inSlot = seg * 2
            val outSlot = inSlot + 1
            val inP = punches.filter { it.slot == inSlot }.minByOrNull { it.time }
            val outP = punches.filter { it.slot == outSlot }.maxByOrNull { it.time }
            val schedIn = times.getOrElse(inSlot) { 0 }
            val schedOut = times.getOrElse(outSlot) { 0 }
            val inAt = TimeU.slotMillis(date, times, inSlot)
            val outAt = TimeU.slotMillis(date, times, outSlot)
            val ab = absences[seg]

            // ---- 半天口径：只有上下班卡都打满，这一节才算满勤 ----
            val satUnit = when {
                ab != null -> 0
                inP != null && outP != null -> unitMax
                !twoSeg && (inP != null || outP != null) -> 1   // 单段班次只打了一边：缺勤半天
                else -> 0
            }
            val explUnit = if (ab != null) unitMax else 0
            satisfiedHalf += satUnit
            explainedHalfRaw += explUnit

            var status: String
            var label: String
            var lateMin = 0
            var earlyMin = 0
            var workMin = 0
            var liveMin = 0
            var overtime = 0

            if (inP != null && outP != null && outP.time > inP.time) {
                workMin = ((outP.time - inP.time) / 60_000L).toInt()
                liveMin = workMin
                val rawOt = outP.time - outAt
                if (rawOt > graceEarly) {
                    overtime = (rawOt / 60_000L).toInt()
                }
            }

            when {
                isFuture -> {
                    status = Status.FUTURE
                    label = "未到"
                }
                ab != null -> {
                    status = Status.EXPLAINED
                    label = ab.reason + if (ab.note.isNotBlank()) " · ${ab.note}" else ""
                }
                !wd.isWorkday -> {
                    if (inP != null || outP != null) {
                        status = Status.REST_WORK
                        label = "休息日加班" + if (inP != null && outP != null) " · ${TimeU.durationCn(workMin)}" else ""
                    } else {
                        status = Status.REST
                        label = "休息"
                    }
                }
                inP == null && outP == null -> {
                    if (isToday && now < outAt + graceEarly) {
                        status = Status.PENDING
                        label = if (now < inAt) "待打卡" else "还未打卡"
                    } else {
                        status = Status.ABSENT
                        label = if (twoSeg) "缺勤半天" else "缺勤 1 天"
                    }
                }
                inP == null -> {
                    status = Status.MISSING
                    label = "缺上班卡 · 缺勤半天"
                }
                outP == null -> {
                    if (isToday && now < outAt + graceEarly) {
                        status = Status.ONGOING
                        label = "进行中"
                        if (now > inP.time) liveMin = ((now - inP.time) / 60_000L).toInt()
                    } else {
                        status = Status.MISSING
                        label = "缺下班卡 · 缺勤半天"
                    }
                }
                else -> {
                    val late = inP.time - inAt
                    val early = outAt - outP.time
                    if (late > graceLate) lateMin = (late / 60_000L).toInt()
                    if (early > graceEarly) earlyMin = (early / 60_000L).toInt()
                    status = when {
                        lateMin > 0 && earlyMin > 0 -> Status.LATE_EARLY
                        lateMin > 0 -> Status.LATE
                        earlyMin > 0 -> Status.EARLY
                        else -> Status.NORMAL
                    }
                    label = when (status) {
                        Status.LATE -> "迟到 $lateMin 分钟"
                        Status.EARLY -> "早退 $earlyMin 分钟"
                        Status.LATE_EARLY -> "迟到 $lateMin 分钟 · 早退 $earlyMin 分钟"
                        else -> "正常"
                    }
                    if (status == Status.NORMAL && overtime >= 5) {
                        label = "正常 · 加班 ${TimeU.durationCn(overtime)}"
                    }
                }
            }

            totalWork += workMin
            totalOt += overtime
            segs.add(
                SegmentResult(
                    segment = seg,
                    name = segmentNames.getOrElse(seg) { "时段" },
                    inSlot = inSlot,
                    outSlot = outSlot,
                    schedIn = schedIn,
                    schedOut = schedOut,
                    inTime = inP?.time,
                    outTime = outP?.time,
                    status = status,
                    statusLabel = label,
                    lateMin = lateMin,
                    earlyMin = earlyMin,
                    workMin = workMin,
                    liveMin = liveMin,
                    overtimeMin = overtime,
                    reason = ab?.reason,
                    note = ab?.note
                )
            )
        }

        // 缺勤半天数：只对已经过去的日期结算；今天不提前算缺勤
        val absentHalf = if (date.isBefore(today)) {
            (2 - satisfiedHalf - explainedHalfRaw).coerceAtLeast(0)
        } else 0

        val (dayStatus, dayLabel) = summarizeDay(
            segs, wd, isFuture, isToday, punches, satisfiedHalf, absentHalf, explainedHalfRaw
        )
        return DayResult(
            date = dateStr,
            localDate = date,
            shift = shift,
            shiftName = shiftName,
            slotNames = slotNames,
            segmentNames = segmentNames,
            season = meta.season,
            times = times,
            meta = meta,
            workday = wd,
            punches = punches,
            segments = segs,
            totalWorkMin = totalWork,
            totalOvertimeMin = totalOt,
            satisfiedHalf = satisfiedHalf,
            absentHalf = absentHalf,
            explainedHalf = explainedHalfRaw,
            dayStatus = dayStatus,
            dayLabel = dayLabel,
            isToday = isToday,
            isFuture = isFuture
        )
    }

    private fun summarizeDay(
        segs: List<SegmentResult>,
        wd: WorkdayInfo,
        isFuture: Boolean,
        isToday: Boolean,
        punches: List<Punch>,
        satisfiedHalf: Int,
        absentHalf: Int,
        explainedHalf: Int
    ): Pair<String, String> {
        if (isFuture) return Status.FUTURE to "未到"
        if (!wd.isWorkday) {
            return if (punches.isNotEmpty()) Status.REST_WORK to "休息日加班" else Status.REST to "休息"
        }

        val lateEarly = segs.filter { it.lateFlag || it.earlyFlag }
        val lateEarlyPair: Pair<String, String> = if (lateEarly.isEmpty()) {
            Status.NORMAL to "全勤"
        } else {
            val onlyLate = lateEarly.all { it.status == Status.LATE }
            val onlyEarly = lateEarly.all { it.status == Status.EARLY }
            when {
                onlyLate -> Status.LATE to "迟到"
                onlyEarly -> Status.EARLY to "早退"
                else -> Status.LATE_EARLY to "迟到早退"
            }
        }

        if (!isToday) {
            if (absentHalf >= 2) return Status.ABSENT_FULL to "缺勤 1 天"
            if (absentHalf == 1) return Status.ABSENT_HALF to "缺勤半天"
            if (explainedHalf >= 2) return Status.EXPLAINED to "已说明 1 天"
            if (explainedHalf == 1) return Status.EXPLAINED_HALF to "已说明半天"
            return lateEarlyPair
        }

        // 今天
        if (satisfiedHalf >= 2) return lateEarlyPair
        if (explainedHalf >= 2) return Status.EXPLAINED to "已说明 1 天"
        if (segs.any { it.status == Status.ABSENT || it.status == Status.MISSING }) {
            return Status.ABSENT_HALF to "缺勤半天"
        }
        if (explainedHalf == 1) return Status.EXPLAINED_HALF to "已说明半天"
        if (segs.all { it.status == Status.PENDING }) return Status.PENDING to "待打卡"
        return Status.ONGOING to "进行中"
    }

    fun monthData(ym: YearMonth, repo: Repo, prefs: Prefs, now: Long = System.currentTimeMillis()): MonthData {
        val today = LocalDate.now()
        val days = ArrayList<DayResult>()
        var monthWorkdays = 0
        var elapsedWorkdays = 0
        var attendedHalf = 0
        var fullDays = 0
        var absentHalfTotal = 0
        var absentWholeDays = 0
        var absentHalfUnits = 0
        var explainedHalfTotal = 0
        var explainedWholeDays = 0
        var explainedHalfUnits = 0
        var work = 0
        var ot = 0
        var lateDays = 0
        var earlyDays = 0
        var lateCount = 0
        var lateMin = 0
        var earlyCount = 0
        var earlyMin = 0

        for (d in 1..ym.lengthOfMonth()) {
            val date = ym.atDay(d)
            val r = dayResult(date.toString(), repo, prefs, now)
            days.add(r)

            work += r.totalWorkMin
            ot += r.totalOvertimeMin

            if (r.workday.isWorkday && !r.isFuture) {
                monthWorkdays++
                attendedHalf += r.satisfiedHalf
                if (r.satisfiedHalf >= 2) fullDays++
                if (r.localDate.isBefore(today)) {
                    elapsedWorkdays++
                    absentHalfTotal += r.absentHalf
                    when (r.absentHalf) {
                        2 -> absentWholeDays++
                        1 -> absentHalfUnits++
                    }
                    explainedHalfTotal += r.explainedHalf
                    when (r.explainedHalf) {
                        2 -> explainedWholeDays++
                        1 -> explainedHalfUnits++
                    }
                    var dayLate = false
                    var dayEarly = false
                    for (seg in r.segments) {
                        when (seg.status) {
                            Status.LATE -> { lateCount++; lateMin += seg.lateMin; dayLate = true }
                            Status.EARLY -> { earlyCount++; earlyMin += seg.earlyMin; dayEarly = true }
                            Status.LATE_EARLY -> {
                                lateCount++; lateMin += seg.lateMin; dayLate = true
                                earlyCount++; earlyMin += seg.earlyMin; dayEarly = true
                            }
                        }
                    }
                    if (dayLate) lateDays++
                    if (dayEarly) earlyDays++
                }
            }
        }

        val summary = MonthSummary(
            monthWorkdays = monthWorkdays,
            elapsedWorkdays = elapsedWorkdays,
            attendedHalfDays = attendedHalf,
            fullAttendanceDays = fullDays,
            absentHalfDays = absentHalfTotal,
            absentWholeDays = absentWholeDays,
            absentHalfUnits = absentHalfUnits,
            explainedHalfDays = explainedHalfTotal,
            explainedWholeDays = explainedWholeDays,
            explainedHalfUnits = explainedHalfUnits,
            totalWorkMin = work,
            totalOvertimeMin = ot,
            lateDays = lateDays,
            earlyDays = earlyDays,
            lateCount = lateCount,
            lateMin = lateMin,
            earlyCount = earlyCount,
            earlyMin = earlyMin
        )
        return MonthData(summary, days)
    }
}

object SeasonSwitcher {
    /** 一键切换夏季/冬季：今天没打卡就今天生效；今天已打卡则保持今日原时间，明天生效。 */
    fun apply(newSeason: Season, repo: Repo, prefs: Prefs, now: Long = System.currentTimeMillis()): String {
        val date = AttendanceCalc.currentAttendanceDate(prefs, repo, now)
        val ds = date.toString()
        val existing = repo.getDayMeta(ds)
        val punches = repo.getPunches(ds)
        prefs.season = newSeason
        return when {
            existing != null && punches.isEmpty() -> {
                repo.saveDayMeta(existing.copy(season = newSeason, times = prefs.getTimes(newSeason, existing.shift)))
                "已切换为${newSeason.label}，今天起生效"
            }
            existing != null && punches.isNotEmpty() ->
                "已切换为${newSeason.label}，今日已打卡仍按原时间，新时间明天生效"
            else -> "已切换为${newSeason.label}"
        }
    }
}