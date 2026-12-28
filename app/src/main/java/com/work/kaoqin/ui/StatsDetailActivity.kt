package com.work.kaoqin.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.Status
import com.work.kaoqin.core.TimeU
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

class StatsDetailActivity : AppCompatActivity() {

    private lateinit var app: App
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var tvDetailHint: TextView
    private lateinit var tvSelectAll: TextView
    private lateinit var btnDeleteSelected: TextView
    private lateinit var llList: LinearLayout
    private var ym: YearMonth = YearMonth.now()
    private var type: String = "attend"

    private data class DetailRow(val date: LocalDate, val text: String)
    private data class SelectableRow(val dateKey: String, val item: View, val check: TextView)

    private var selectionMode = false
    private val selectedDates = LinkedHashSet<String>()
    private val selectableRows = ArrayList<SelectableRow>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_stats_detail)
        applyEdgeToEdge(findViewById(R.id.detailRoot), true)

        app = application as App
        type = intent.getStringExtra("type") ?: "attend"
        ym = try {
            YearMonth.parse(intent.getStringExtra("ym") ?: YearMonth.now().toString())
        } catch (_: Exception) {
            YearMonth.now()
        }
        tvTitle = findViewById(R.id.tvDetailTitle)
        tvSubtitle = findViewById(R.id.tvDetailSubtitle)
        tvDetailHint = findViewById(R.id.tvDetailHint)
        tvSelectAll = findViewById(R.id.tvSelectAll)
        btnDeleteSelected = findViewById(R.id.btnDeleteSelected)
        llList = findViewById(R.id.llDetailList)
        findViewById<View>(R.id.btnBack).setOnClickListener {
            if (selectionMode) exitSelectionMode() else finish()
        }
        tvSelectAll.setOnClickListener { toggleSelectAll() }
        btnDeleteSelected.setOnClickListener { confirmDeleteSelected() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selectionMode) {
                    exitSelectionMode()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        render()
    }

    private fun formatDays(half: Int): String = if (half % 2 == 0) "${half / 2}" else "${half / 2}.5"

    private fun explainParts(d: com.work.kaoqin.core.DayResult): String {
        val segs = d.segments.filter { it.status == Status.EXPLAINED }
        if (segs.isEmpty()) return "已说明"
        val first = segs.first()
        if (segs.size > 1 && segs.all { it.reason == first.reason && it.note == first.note }) {
            val note = if (!first.note.isNullOrBlank()) "（${first.note}）" else ""
            return "${first.reason ?: "已说明"}$note"
        }
        return segs.joinToString("；") { seg ->
            val note = if (!seg.note.isNullOrBlank()) "（${seg.note}）" else ""
            "${seg.name}：${seg.reason ?: "已说明"}$note"
        }
    }

    private fun openDayDetail(date: LocalDate) {
        startActivity(
            Intent(this, DayDetailActivity::class.java).putExtra("date", date.toString())
        )
    }

    private fun render() {
        selectionMode = false
        selectedDates.clear()
        selectableRows.clear()
        llList.removeAllViews()
        tvSelectAll.visibility = View.GONE
        btnDeleteSelected.visibility = View.GONE
        tvDetailHint.visibility = View.GONE

        val data = AttendanceCalc.monthData(ym, app.repo, app.prefs)
        val days = data.days
        val s = data.summary
        val today = LocalDate.now()
        val monthPrefix = "${ym.year}年${ym.monthValue}月"

        when (type) {
            "attend" -> {
                tvTitle.text = "出勤明细"
                tvSubtitle.text = "$monthPrefix · 出勤 ${formatDays(s.attendedHalfDays)} 天 · 全勤 ${s.fullAttendanceDays} 天 · 应出勤 ${s.monthWorkdays} 天"
                val fullDays = days.filter { !it.isFuture && it.workday.isWorkday && it.satisfiedHalf >= 2 }
                val halfDays = days.filter { !it.isFuture && it.workday.isWorkday && it.satisfiedHalf == 1 }
                addSection(
                    "全天出勤 · ${fullDays.size} 天",
                    fullDays.map { d ->
                        val extra = when (d.dayStatus) {
                            Status.LATE, Status.EARLY, Status.LATE_EARLY -> " · ${d.dayLabel}"
                            else -> ""
                        }
                        DetailRow(d.localDate, "全天满勤$extra")
                    }
                )
                addSection(
                    "半天出勤 · ${halfDays.size} 个半天",
                    halfDays.map { d ->
                        val extra = when {
                            d.isToday -> " · 今天进行中"
                            d.dayStatus == Status.ABSENT_HALF -> " · 另一半天缺勤"
                            d.dayStatus == Status.EXPLAINED_HALF -> " · 另一半天已说明"
                            else -> ""
                        }
                        DetailRow(d.localDate, "半天满勤$extra")
                    }
                )
            }

            "hours" -> {
                tvTitle.text = "工时明细"
                val otText = if (s.totalOvertimeMin > 0) " · 加班 ${TimeU.durationCn(s.totalOvertimeMin)}" else ""
                tvSubtitle.text = "$monthPrefix · 总工时 ${String.format(Locale.CHINA, "%.1f", s.totalWorkMin / 60f)} 小时$otText"
                val worked = days.filter { it.totalWorkMin > 0 }
                addSection(
                    "有工时记录 · ${worked.size} 天",
                    worked.map { d ->
                        val ot = if (d.totalOvertimeMin > 0) " · 加班 ${TimeU.durationCn(d.totalOvertimeMin)}" else ""
                        DetailRow(d.localDate, "${String.format(Locale.CHINA, "%.1f", d.totalWorkMin / 60f)} 小时$ot")
                    }
                )
            }

            "absent" -> {
                tvTitle.text = "缺勤明细"
                tvSubtitle.text = "$monthPrefix · 全天 ${s.absentWholeDays} 天 · 半天 ${s.absentHalfUnits} 个半天 · 迟到 ${s.lateDays} 天 · 早退 ${s.earlyDays} 天"
                val pastWork = days.filter { it.localDate.isBefore(today) && it.workday.isWorkday }
                val fullAbsent = pastWork.filter { it.absentHalf >= 2 }
                val halfAbsent = pastWork.filter { it.absentHalf == 1 }

                addSection(
                    "全天缺勤 · ${fullAbsent.size} 天",
                    fullAbsent.map { d ->
                        val missing = d.segments
                            .filter { it.status == Status.ABSENT || it.status == Status.MISSING }
                            .joinToString("、") { seg ->
                                val what = if (seg.status == Status.ABSENT) "未打卡" else seg.statusLabel.substringBefore(" ·")
                                "${seg.name}$what"
                            }
                        DetailRow(d.localDate, "缺勤 1 天（2 个半天）" + if (missing.isNotBlank()) " · $missing" else "")
                    }
                )
                addSection(
                    "半天缺勤 · ${halfAbsent.size} 个半天",
                    halfAbsent.map { d ->
                        val missing = d.segments
                            .filter { it.status == Status.ABSENT || it.status == Status.MISSING }
                            .joinToString("、") { seg ->
                                val what = if (seg.status == Status.ABSENT) "未打卡" else seg.statusLabel.substringBefore(" ·")
                                "${seg.name}$what"
                            }
                        DetailRow(d.localDate, "缺勤半天 · $missing")
                    }
                )

                val lateDayList = pastWork.filter { d -> d.segments.any { it.lateFlag } }
                val earlyDayList = pastWork.filter { d -> d.segments.any { it.earlyFlag } }
                addSection(
                    "迟到 · ${lateDayList.size} 天（${s.lateCount} 次）",
                    lateDayList.map { d ->
                        val parts = d.segments.filter { it.lateFlag }.joinToString("、") { "${it.name} 迟到 ${it.lateMin} 分钟" }
                        DetailRow(d.localDate, parts)
                    }
                )
                addSection(
                    "早退 · ${earlyDayList.size} 天（${s.earlyCount} 次）",
                    earlyDayList.map { d ->
                        val parts = d.segments.filter { it.earlyFlag }.joinToString("、") { "${it.name} 早退 ${it.earlyMin} 分钟" }
                        DetailRow(d.localDate, parts)
                    }
                )
            }

            "explain" -> {
                tvTitle.text = "情况说明明细"
                tvSubtitle.text = "$monthPrefix · 全天说明 ${s.explainedWholeDays} 天 · 半天说明 ${s.explainedHalfUnits} 个半天"
                tvDetailHint.visibility = View.VISIBLE
                tvDetailHint.text = "长按任一条可勾选，支持多选删除；点按条目仍可进入当天详情"
                val pastWork = days.filter { it.localDate.isBefore(today) && it.workday.isWorkday }
                val fullExplained = pastWork.filter { it.explainedHalf >= 2 }
                val halfExplained = pastWork.filter { it.explainedHalf == 1 }

                addSection(
                    "全天说明 · ${fullExplained.size} 天",
                    fullExplained.map { d -> DetailRow(d.localDate, "全天说明 · ${explainParts(d)}") },
                    selectable = true
                )
                addSection(
                    "半天说明 · ${halfExplained.size} 个半天",
                    halfExplained.map { d -> DetailRow(d.localDate, "半天说明 · ${explainParts(d)}") },
                    selectable = true
                )
            }

            "late" -> {
                tvTitle.text = "迟到 / 早退明细"
                tvSubtitle.text = "$monthPrefix · 迟到 ${s.lateDays} 天（${s.lateCount} 次）· 早退 ${s.earlyDays} 天（${s.earlyCount} 次）"
                val pastWork = days.filter { it.localDate.isBefore(today) && it.workday.isWorkday }
                val lateDayList = pastWork.filter { d -> d.segments.any { it.lateFlag } }
                val earlyDayList = pastWork.filter { d -> d.segments.any { it.earlyFlag } }
                addSection(
                    "迟到 · ${lateDayList.size} 天（${s.lateCount} 次）",
                    lateDayList.map { d ->
                        val parts = d.segments.filter { it.lateFlag }.joinToString("、") { "${it.name} 迟到 ${it.lateMin} 分钟" }
                        DetailRow(d.localDate, parts)
                    }
                )
                addSection(
                    "早退 · ${earlyDayList.size} 天（${s.earlyCount} 次）",
                    earlyDayList.map { d ->
                        val parts = d.segments.filter { it.earlyFlag }.joinToString("、") { "${it.name} 早退 ${it.earlyMin} 分钟" }
                        DetailRow(d.localDate, parts)
                    }
                )
            }
        }
    }

    private fun addSection(title: String, rows: List<DetailRow>, selectable: Boolean = false) {
        val header = TextView(this)
        header.text = title
        header.textSize = 13.5f
        header.setTypeface(header.typeface, Typeface.BOLD)
        header.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        header.background = roundedBg(0xFFF1F5F9.toInt(), 8f)
        header.setPadding(dp(10), dp(7), dp(10), dp(7))
        val hlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        hlp.topMargin = dp(14)
        hlp.bottomMargin = dp(2)
        header.layoutParams = hlp
        llList.addView(header)

        if (rows.isEmpty()) {
            val empty = TextView(this)
            empty.text = "暂无"
            empty.textSize = 13f
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
            empty.setPadding(dp(4), dp(10), dp(4), dp(10))
            llList.addView(empty)
            return
        }

        val inflater = LayoutInflater.from(this)
        rows.forEachIndexed { index, row ->
            val item = inflater.inflate(R.layout.item_stat_row, llList, false)
            val tvDate = item.findViewById<TextView>(R.id.tvRowDate)
            val tvText = item.findViewById<TextView>(R.id.tvRowText)
            tvDate.text = TimeU.mdWeekCn(row.date)
            tvText.text = row.text

            if (selectable) {
                val check = item.findViewById<TextView>(R.id.tvRowCheck)
                val dateKey = row.date.toString()
                selectableRows.add(SelectableRow(dateKey, item, check))
                item.setOnLongClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    if (!selectionMode) {
                        selectionMode = true
                        selectedDates.add(dateKey)
                        updateSelectionUi()
                    } else {
                        toggleDate(dateKey)
                    }
                    true
                }
                item.setOnClickListener {
                    if (selectionMode) toggleDate(dateKey) else openDayDetail(row.date)
                }
            } else {
                item.setOnClickListener { openDayDetail(row.date) }
            }
            llList.addView(item)

            if (index < rows.size - 1) {
                val divider = View(this)
                divider.setBackgroundColor(ContextCompat.getColor(this, R.color.divider))
                llList.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            }
        }
    }

    // ---------------- 情况说明：长按多选删除 ----------------

    private fun toggleDate(dateKey: String) {
        if (!selectedDates.add(dateKey)) selectedDates.remove(dateKey)
        if (selectedDates.isEmpty()) exitSelectionMode() else updateSelectionUi()
    }

    private fun toggleSelectAll() {
        if (!selectionMode) return
        val allSelected = selectableRows.isNotEmpty() && selectedDates.size == selectableRows.size
        if (allSelected) {
            exitSelectionMode()
            return
        }
        selectableRows.forEach { selectedDates.add(it.dateKey) }
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (!selectionMode) return
        if (selectedDates.isEmpty()) {
            exitSelectionMode()
            return
        }
        val primary = ContextCompat.getColor(this, R.color.primary)
        selectableRows.forEach { r ->
            val checked = r.dateKey in selectedDates
            r.check.visibility = View.VISIBLE
            if (checked) {
                r.check.text = "✓"
                r.check.setTextColor(Color.WHITE)
                r.check.background = roundedBg(primary, 11f)
                r.item.setBackgroundColor(0xFFEAF2FF.toInt())
            } else {
                r.check.text = ""
                r.check.setTextColor(Color.TRANSPARENT)
                r.check.background = roundedBg(Color.WHITE, 11f, 0xFFCBD5E1.toInt(), 1.5f)
                r.item.setBackgroundColor(Color.TRANSPARENT)
            }
        }
        tvTitle.text = "已选 ${selectedDates.size} 项"
        tvSubtitle.text = "删除仅移除所选日期的缺勤 / 请假说明，不影响打卡记录"
        tvDetailHint.text = "点选日期增减选择 · 返回键退出多选"
        tvDetailHint.visibility = View.VISIBLE
        tvSelectAll.visibility = View.VISIBLE
        btnDeleteSelected.visibility = View.VISIBLE
        val allSelected = selectableRows.isNotEmpty() && selectedDates.size == selectableRows.size
        tvSelectAll.text = if (allSelected) "取消全选" else "全选"
    }

    private fun exitSelectionMode() {
        selectionMode = false
        selectedDates.clear()
        render()
    }

    private fun confirmDeleteSelected() {
        val dates = selectedDates.toList()
        if (dates.isEmpty()) return
        val preview = dates.take(5).joinToString("、") { key ->
            try {
                val d = LocalDate.parse(key)
                "${d.monthValue}月${d.dayOfMonth}日"
            } catch (_: Exception) {
                key
            }
        } + if (dates.size > 5) " 等 ${dates.size} 天" else ""
        val message = "将删除以下 ${dates.size} 个日期的全部缺勤 / 请假说明：\n$preview\n\n只删除说明，不会删除当天打卡记录；删除后无法恢复。"

        val dialog = AlertDialog.Builder(this)
            .setTitle("删除情况说明")
            .setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                setTextColor(ContextCompat.getColor(this@StatsDetailActivity, R.color.danger))
                setOnClickListener {
                    val n = selectedDates.size
                    val keys = selectedDates.toList()
                    app.repo.deleteAbsencesByDates(keys)
                    dialog.dismiss()
                    selectionMode = false
                    selectedDates.clear()
                    render()
                    Toast.makeText(this@StatsDetailActivity, "已删除 $n 个日期的说明", Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()
    }
}