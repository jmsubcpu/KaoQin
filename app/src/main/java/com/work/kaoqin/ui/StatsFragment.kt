package com.work.kaoqin.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.DayResult
import com.work.kaoqin.core.ShiftType
import com.work.kaoqin.core.Status
import com.work.kaoqin.core.TimeU
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

class StatsFragment : Fragment(R.layout.fragment_stats) {

    private lateinit var tvMonth: TextView
    private lateinit var tvBackToMonth: TextView
    private lateinit var tvHolidayWarn: TextView
    private lateinit var btnPrevMonth: MaterialButton
    private lateinit var btnNextMonth: MaterialButton
    private lateinit var tvAttendVal: TextView
    private lateinit var tvAttendSub: TextView
    private lateinit var tvHoursVal: TextView
    private lateinit var tvHoursSub: TextView
    private lateinit var tvAbsentVal: TextView
    private lateinit var tvAbsentSub: TextView
    private lateinit var tvBreakdownFull: TextView
    private lateinit var tvBreakdownHalf: TextView
    private lateinit var gridCal: GridLayout
    private lateinit var llLegend: LinearLayout
    private lateinit var llAbsences: LinearLayout
    private lateinit var tvAbsenceEmpty: TextView

    private var currentMonth: YearMonth = YearMonth.now()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvMonth = view.findViewById(R.id.tvMonth)
        tvBackToMonth = view.findViewById(R.id.tvBackToMonth)
        tvHolidayWarn = view.findViewById(R.id.tvHolidayWarn)
        tvHolidayWarn.background = roundedBg(0xFFFDEED4.toInt(), 10f)
        btnPrevMonth = view.findViewById(R.id.btnPrevMonth)
        btnNextMonth = view.findViewById(R.id.btnNextMonth)
        tvAttendVal = view.findViewById(R.id.tvAttendVal)
        tvAttendSub = view.findViewById(R.id.tvAttendSub)
        tvHoursVal = view.findViewById(R.id.tvHoursVal)
        tvHoursSub = view.findViewById(R.id.tvHoursSub)
        tvAbsentVal = view.findViewById(R.id.tvAbsentVal)
        tvAbsentSub = view.findViewById(R.id.tvAbsentSub)
        tvBreakdownFull = view.findViewById(R.id.tvBreakdownFull)
        tvBreakdownHalf = view.findViewById(R.id.tvBreakdownHalf)
        gridCal = view.findViewById(R.id.gridCal)
        llLegend = view.findViewById(R.id.llLegend)
        llAbsences = view.findViewById(R.id.llAbsences)
        tvAbsenceEmpty = view.findViewById(R.id.tvAbsenceEmpty)

        btnPrevMonth.setOnClickListener {
            currentMonth = currentMonth.minusMonths(1)
            refresh()
        }
        btnNextMonth.setOnClickListener {
            if (currentMonth.isBefore(YearMonth.now().plusMonths(12))) {
                currentMonth = currentMonth.plusMonths(1)
                refresh()
            }
        }
        tvMonth.setOnClickListener { showMonthPickerDialog() }
        tvBackToMonth.setOnClickListener {
            currentMonth = YearMonth.now()
            refresh()
        }
        view.findViewById<View>(R.id.cardAttend).setOnClickListener { openDetail("attend") }
        view.findViewById<View>(R.id.cardHours).setOnClickListener { openDetail("hours") }
        view.findViewById<View>(R.id.cardAbsent).setOnClickListener { openDetail("absent") }
        view.findViewById<View>(R.id.cardBreakdown).setOnClickListener { openDetail("explain") }
        buildLegend()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun openDetail(type: String) {
        startActivity(
            Intent(requireContext(), StatsDetailActivity::class.java)
                .putExtra("type", type)
                .putExtra("ym", currentMonth.toString())
        )
    }

    private fun app(): App = requireActivity().application as App

    /** 半天数转天数文字：4 -> "2"，3 -> "1.5" */
    private fun formatDays(half: Int): String = if (half % 2 == 0) "${half / 2}" else "${half / 2}.5"

    private fun buildLegend() {
        llLegend.removeAllViews()
        // symbol, label, color
        val entries = listOf(
            Triple("●", "全勤", 0xFF15803D.toInt()),
            Triple("●", "迟到/早退", 0xFFB45309.toInt()),
            Triple("●", "缺勤1天", 0xFFDC2626.toInt()),
            Triple("○", "缺勤半天", 0xFFDC2626.toInt()),
            Triple("●", "已说明1天", 0xFF475569.toInt()),
            Triple("○", "已说明半天", 0xFF475569.toInt()),
            Triple("全/半", "已说明角标", 0xFF475569.toInt()),
            Triple("●", "加班", 0xFF6D28D9.toInt()),
            Triple("休", "休息日", 0xFFEF4444.toInt()),
            Triple("班", "调休上班", 0xFF2563EB.toInt())
        )
        for ((symbol, label, color) in entries) {
            val tv = TextView(requireContext())
            tv.text = "$symbol $label"
            tv.setTextColor(color)
            tv.textSize = 11f
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = dp(10)
            tv.layoutParams = lp
            llLegend.addView(tv)
        }
    }

    private fun showMonthPickerDialog() {
        if (!isAdded) return
        val ctx = requireContext()
        val nowMonth = YearMonth.now()
        val maxMonth = nowMonth.plusMonths(12)
        val minYear = minOf(2020, currentMonth.year)
        var pickerYear = currentMonth.year
        var dialogRef: AlertDialog? = null

        val ll = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        val yearRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnPrevYear = TextView(ctx).apply {
            text = "‹"
            textSize = 22f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Color.parseColor("#0F172A"))
            background = roundedBg(0xFFF1F5F9.toInt(), 10f)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        val tvYear = TextView(ctx).apply {
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
        }
        val btnNextYear = TextView(ctx).apply {
            text = "›"
            textSize = 22f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Color.parseColor("#0F172A"))
            background = roundedBg(0xFFF1F5F9.toInt(), 10f)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        yearRow.addView(btnPrevYear)
        yearRow.addView(tvYear, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        yearRow.addView(btnNextYear)
        ll.addView(yearRow)

        val grid = GridLayout(ctx).apply { columnCount = 4 }
        val gridLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gridLp.topMargin = dp(10)
        ll.addView(grid, gridLp)

        val hint = TextView(ctx).apply {
            text = "点击月份直接跳转；可查看过去月份及未来 12 个月"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(8), 0, 0)
        }
        ll.addView(hint)

        fun rebuild() {
            tvYear.text = "${pickerYear}年"
            btnPrevYear.alpha = if (pickerYear > minYear) 1f else 0.35f
            btnNextYear.alpha = if (pickerYear < maxMonth.year) 1f else 0.35f
            grid.removeAllViews()
            for (m in 1..12) {
                val ym = YearMonth.of(pickerYear, m)
                val selected = ym == currentMonth
                val disabled = ym.isAfter(maxMonth)
                val cell = TextView(ctx).apply {
                    text = "${m}月"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(
                        when {
                            selected -> Color.WHITE
                            disabled -> 0xFFCBD5E1.toInt()
                            else -> 0xFF334155.toInt()
                        }
                    )
                    background = when {
                        selected -> roundedBg(0xFF2563EB.toInt(), 10f)
                        disabled -> roundedBg(0xFFF8FAFC.toInt(), 10f)
                        else -> roundedBg(0xFFF1F5F9.toInt(), 10f)
                    }
                }
                val lp = GridLayout.LayoutParams(GridLayout.spec((m - 1) / 4), GridLayout.spec((m - 1) % 4, 1f))
                lp.width = 0
                lp.height = dp(42)
                lp.setMargins(dp(4), dp(4), dp(4), dp(4))
                cell.layoutParams = lp
                if (!disabled) {
                    cell.setOnClickListener {
                        currentMonth = ym
                        refresh()
                        dialogRef?.dismiss()
                    }
                }
                grid.addView(cell)
            }
        }

        btnPrevYear.setOnClickListener {
            if (pickerYear > minYear) {
                pickerYear--
                rebuild()
            }
        }
        btnNextYear.setOnClickListener {
            if (pickerYear < maxMonth.year) {
                pickerYear++
                rebuild()
            }
        }
        rebuild()

        val dialog = AlertDialog.Builder(ctx)
            .setTitle("选择年月")
            .setView(ll)
            .setNegativeButton("取消", null)
            .setNeutralButton("回到本月") { _, _ ->
                currentMonth = nowMonth
                refresh()
            }
            .create()
        dialogRef = dialog
        dialog.show()
    }

    private fun refresh() {
        if (!isAdded) return
        val a = app()
        val data = AttendanceCalc.monthData(currentMonth, a.repo, a.prefs)
        val s = data.summary

        tvMonth.text = "${currentMonth.year}年${currentMonth.monthValue}月 ▾"
        tvBackToMonth.visibility = if (currentMonth == YearMonth.now()) View.GONE else View.VISIBLE
        btnNextMonth.isEnabled = currentMonth.isBefore(YearMonth.now().plusMonths(12))
        if (a.prefs.useStatutory && currentMonth.year !in a.repo.getHolidayYears()) {
            val y = currentMonth.year
            tvHolidayWarn.text = if (y == LocalDate.now().year) {
                "缺少 $y 年节假日数据：暂按每周固定工作日判断。请到“设置”在线更新或导入节假日数据。"
            } else {
                "缺少 $y 年节假日数据：该年按每周固定工作日判断。"
            }
            tvHolidayWarn.visibility = View.VISIBLE
        } else {
            tvHolidayWarn.visibility = View.GONE
        }

        tvAttendVal.text = "${formatDays(s.attendedHalfDays)} 天"
        tvAttendSub.text = "全勤 ${s.fullAttendanceDays} 天 · 应出勤 ${s.monthWorkdays} 天"

        tvHoursVal.text = String.format(Locale.CHINA, "%.1f h", s.totalWorkMin / 60f)
        tvHoursSub.text = if (s.totalOvertimeMin > 0) "含加班 ${TimeU.durationCn(s.totalOvertimeMin)}" else "暂无加班"

        // 缺勤卡片：整天和半天分开，排成两行（如“15 天”换行“2 个半天”）；迟到、早退合并到副标题和明细页
        val whole = s.absentWholeDays
        val halfUnits = s.absentHalfUnits
        when {
            whole > 0 && halfUnits > 0 -> {
                val sp = SpannableStringBuilder()
                sp.append("${whole} 天\n")
                val second = SpannableString("${halfUnits} 个半天")
                second.setSpan(RelativeSizeSpan(0.72f), 0, second.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sp.append(second)
                tvAbsentVal.text = sp
            }
            whole > 0 -> tvAbsentVal.text = "${whole} 天"
            halfUnits > 0 -> tvAbsentVal.text = "${halfUnits} 个半天"
            else -> tvAbsentVal.text = "0 天"
        }
        val lateLine = buildString {
            if (s.lateDays > 0) append("迟到${s.lateDays}天")
            if (s.lateDays > 0 && s.earlyDays > 0) append(" · ")
            if (s.earlyDays > 0) append("早退${s.earlyDays}天")
        }
        val absentLine = when {
            s.absentHalfDays > 0 -> "折合 ${formatDays(s.absentHalfDays)} 天"
            lateLine.isNotEmpty() -> ""
            else -> "本月暂无缺勤"
        }
        tvAbsentSub.text = listOf(absentLine, lateLine).filter { it.isNotEmpty() }.joinToString("\n")

        // 情况说明卡片：只统计全天说明 / 半天说明
        tvBreakdownFull.text = "${s.explainedWholeDays} 天"
        setBreakdownHalfValue(tvBreakdownHalf, s.explainedHalfUnits)

        buildCalendar(data.days)
        buildAbsenceList(data.days)
    }

    /** 情况说明卡片里的半天数：第一行“X 个半天”，第二行小字“合 Y 天” */
    private fun setBreakdownHalfValue(tv: TextView, halfUnits: Int) {
        if (halfUnits == 0) {
            tv.text = "0 个半天"
            return
        }
        val sp = SpannableStringBuilder()
        sp.append("${halfUnits} 个半天")
        val second = SpannableString("\n合 ${formatDays(halfUnits)} 天")
        second.setSpan(RelativeSizeSpan(0.72f), 0, second.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.append(second)
        tv.text = sp
    }

    private fun buildCalendar(days: List<DayResult>) {
        gridCal.removeAllViews()
        gridCal.columnCount = 7
        val offset = currentMonth.atDay(1).dayOfWeek.value - 1 // 周一 = 0
        val ctx = requireContext()

        for (i in 0 until offset) {
            val empty = FrameLayout(ctx)
            val lp = GridLayout.LayoutParams(GridLayout.spec(i / 7), GridLayout.spec(i % 7, 1f))
            lp.width = 0
            lp.height = dp(46)
            lp.setMargins(dp(2), dp(2), dp(2), dp(2))
            empty.layoutParams = lp
            gridCal.addView(empty)
        }

        for (d in days) {
            val idx = offset + d.localDate.dayOfMonth - 1
            val cell = FrameLayout(ctx)

            val tv = TextView(ctx)
            tv.text = d.localDate.dayOfMonth.toString()
            tv.gravity = Gravity.CENTER
            tv.textSize = 14f

            val st = statusStyle(d.dayStatus)
            val bgColor: Int? = when (d.dayStatus) {
                Status.REST, Status.FUTURE -> null
                Status.PENDING -> if (d.isToday) 0xFFE8F0FE.toInt() else null
                else -> st.bg
            }
            val fg: Int = when (d.dayStatus) {
                Status.REST, Status.FUTURE -> 0xFF94A3B8.toInt()
                Status.PENDING -> 0xFF64748B.toInt()
                else -> st.fg
            }
            tv.setTextColor(fg)
            cell.addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

            // 右上角角标：休息日标“休”；已填写说明的标“全”（整天）或“半”（半天）；调休上班日标“班”
            val markerText: String?
            val markerColor: Int
            when {
                !d.workday.isWorkday -> {
                    markerText = "休"
                    markerColor = 0xFFEF4444.toInt()
                }
                !d.isFuture && d.explainedHalf >= 2 -> {
                    markerText = "全"
                    markerColor = 0xFF475569.toInt()
                }
                !d.isFuture && d.explainedHalf == 1 -> {
                    markerText = "半"
                    markerColor = 0xFF475569.toInt()
                }
                d.workday.source == "调休上班" -> {
                    markerText = "班"
                    markerColor = 0xFF2563EB.toInt()
                }
                else -> {
                    markerText = null
                    markerColor = 0
                }
            }
            if (markerText != null) {
                val mark = TextView(ctx)
                mark.text = markerText
                mark.textSize = 9f
                mark.setTextColor(markerColor)
                mark.setTypeface(mark.typeface, Typeface.BOLD)
                val mlp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
                mlp.topMargin = dp(2)
                mlp.marginEnd = dp(4)
                cell.addView(mark, mlp)
            }

            cell.background = when {
                d.isToday -> roundedBg(bgColor ?: 0xFFFFFFFF.toInt(), 10f, 0xFF2563EB.toInt(), 2f)
                st.outline -> roundedBg(st.bg, 10f, st.fg, 1.5f)
                bgColor != null -> roundedBg(bgColor, 10f)
                else -> null
            }

            val lp = GridLayout.LayoutParams(GridLayout.spec(idx / 7), GridLayout.spec(idx % 7, 1f))
            lp.width = 0
            lp.height = dp(46)
            lp.setMargins(dp(2), dp(2), dp(2), dp(2))
            cell.layoutParams = lp

            // 所有日期都可点开：未来日期方便提前调整工作日 / 休息日
            cell.isClickable = true
            cell.setOnClickListener {
                startActivity(
                    Intent(requireContext(), DayDetailActivity::class.java).putExtra("date", d.date)
                )
            }
            gridCal.addView(cell)
        }
    }

    private fun buildAbsenceList(days: List<DayResult>) {
        llAbsences.removeAllViews()
        var count = 0
        val today = LocalDate.now()
        for (d in days) {
            // 只列出已经过去的工作日；今天还没过完，不提前记缺勤
            if (!d.localDate.isBefore(today)) continue
            if (!d.workday.isWorkday) continue
            val twoSeg = d.segments.size >= 2
            for (seg in d.segments) {
                // 缺勤明细只列未说明的缺勤 / 缺卡；请假等说明放到“情况说明”里单独查看
                if (seg.status != Status.ABSENT && seg.status != Status.MISSING) continue
                val item = layoutInflater.inflate(R.layout.item_absence, llAbsences, false)
                val tvTitle = item.findViewById<TextView>(R.id.tvAbsTitle)
                val tvScope = item.findViewById<TextView>(R.id.tvAbsScope)
                val tvStatus = item.findViewById<TextView>(R.id.tvAbsStatus)
                val tvDesc = item.findViewById<TextView>(R.id.tvAbsDesc)
                tvTitle.text = "${d.localDate.monthValue}月${d.localDate.dayOfMonth}日 · ${seg.name}"
                val sc = scopeStyle(!twoSeg)
                tvScope.text = if (twoSeg) "半天" else "全天"
                tvScope.setTextColor(sc.fg)
                tvScope.background = roundedBg(sc.bg, 7f)
                if (seg.status == Status.ABSENT) {
                    tvStatus.text = "缺勤"
                    tvStatus.setTextColor(0xFFDC2626.toInt())
                    tvStatus.background = roundedBg(0xFFFDE8E8.toInt(), 7f)
                    tvDesc.text = "未说明，点击填写原因"
                } else {
                    tvStatus.text = "缺卡"
                    tvStatus.setTextColor(0xFFB45309.toInt())
                    tvStatus.background = roundedBg(0xFFFDEED4.toInt(), 7f)
                    tvDesc.text = "${seg.statusLabel.substringBefore(" ·")}，点击补卡或说明"
                }
                item.setOnClickListener {
                    startActivity(
                        Intent(requireContext(), DayDetailActivity::class.java).putExtra("date", d.date)
                    )
                }
                llAbsences.addView(item)
                count++
            }
        }
        tvAbsenceEmpty.visibility = if (count == 0) View.VISIBLE else View.GONE
    }
}