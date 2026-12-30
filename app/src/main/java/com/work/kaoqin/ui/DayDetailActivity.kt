package com.work.kaoqin.ui

import android.app.TimePickerDialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.DayResult
import com.work.kaoqin.core.SegmentResult
import com.work.kaoqin.core.ShiftType
import com.work.kaoqin.core.Status
import com.work.kaoqin.core.TimeU
import com.work.kaoqin.data.Absence
import com.work.kaoqin.data.DayOverride
import com.work.kaoqin.data.Punch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class DayDetailActivity : AppCompatActivity() {

    private lateinit var app: App
    private lateinit var dateStr: String
    private lateinit var tvDate: TextView
    private lateinit var tvDayStatus: TextView
    private lateinit var tvShiftInfo: TextView
    private lateinit var tvTimeInfo: TextView
    private lateinit var tvWorkStatus: TextView
    private lateinit var llSegments: LinearLayout
    private lateinit var llPunches: LinearLayout
    private lateinit var tvNoPunch: TextView
    private lateinit var btnAddPunch: TextView
    private var current: DayResult? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_day_detail)
        applyEdgeToEdge(findViewById(R.id.detailRoot), true)

        app = application as App
        dateStr = intent.getStringExtra("date") ?: LocalDate.now().toString()

        tvDate = findViewById(R.id.tvDate)
        tvDayStatus = findViewById(R.id.tvDayStatus)
        tvShiftInfo = findViewById(R.id.tvShiftInfo)
        tvTimeInfo = findViewById(R.id.tvTimeInfo)
        tvWorkStatus = findViewById(R.id.tvWorkStatus)
        llSegments = findViewById(R.id.llSegments)
        llPunches = findViewById(R.id.llPunches)
        tvNoPunch = findViewById(R.id.tvNoPunch)
        btnAddPunch = findViewById(R.id.btnAddPunch)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.rowWorkday).setOnClickListener { showWorkdayDialog() }
        btnAddPunch.setOnClickListener { showAddPunchDialog() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val r = AttendanceCalc.dayResult(dateStr, app.repo, app.prefs)
        current = r
        val d = r.localDate
        tvDate.text = "${d.monthValue}月${d.dayOfMonth}日 ${TimeU.weekCn(d)}"

        val st = statusStyle(r.dayStatus)
        tvDayStatus.text = r.dayLabel
        tvDayStatus.setTextColor(st.fg)
        tvDayStatus.background = if (st.outline) roundedBg(st.bg, 10f, st.fg, 1.5f) else roundedBg(st.bg, 10f)

        tvShiftInfo.text = "${r.shiftName} · ${r.season.label}"
        tvTimeInfo.text = TimeU.timesSummary(r.shift, r.times)
        val wd = r.workday
        tvWorkStatus.text = "${if (wd.isWorkday) "工作日" else "休息日"} · ${wd.detail}（${wd.source}）"

        // 各时段
        llSegments.removeAllViews()
        for (seg in r.segments) {
            val item = layoutInflater.inflate(R.layout.item_segment, llSegments, false)
            val tvSegName = item.findViewById<TextView>(R.id.tvSegName)
            val tvSegStatus = item.findViewById<TextView>(R.id.tvSegStatus)
            val tvSegSched = item.findViewById<TextView>(R.id.tvSegSched)
            val tvSegActual = item.findViewById<TextView>(R.id.tvSegActual)
            val llSegReason = item.findViewById<LinearLayout>(R.id.llSegReason)
            val tvReasonTag = item.findViewById<TextView>(R.id.tvSegReasonTag)
            val tvReasonNote = item.findViewById<TextView>(R.id.tvSegReasonNote)
            val btnAction = item.findViewById<TextView>(R.id.btnSegAction)

            tvSegName.text = seg.name
            tvSegStatus.text = seg.statusLabel
            val ss = statusStyle(seg.status)
            tvSegStatus.setTextColor(ss.fg)
            tvSegStatus.background = if (ss.outline) roundedBg(ss.bg, 8f, ss.fg, 1.5f) else roundedBg(ss.bg, 8f)

            tvSegSched.text = TimeU.segScheduleCn(r.times, seg.segment)
            val inStr = seg.inTime?.let { "到 ${TimeU.hmOfDay(it)}" } ?: "到 —"
            val outStr = seg.outTime?.let { "离 ${TimeU.hmOfDay(it)}" } ?: "离 —"
            var actualLine = "$inStr  ·  $outStr"
            if (seg.workMin > 0) actualLine += "  ·  工时 ${TimeU.durationCn(seg.workMin)}"
            tvSegActual.text = actualLine

            if (seg.reason != null && seg.status == Status.EXPLAINED) {
                llSegReason.visibility = View.VISIBLE
                val reason = seg.reason.trim().ifEmpty { "已说明" }
                val rs = reasonStyle(reason)
                tvReasonTag.text = reason
                tvReasonTag.setTextColor(rs.fg)
                tvReasonTag.background = roundedBg(rs.bg, 7f)
                val note = seg.note?.trim().orEmpty()
                if (note.isNotEmpty()) {
                    tvReasonNote.visibility = View.VISIBLE
                    tvReasonNote.text = note
                } else {
                    tvReasonNote.visibility = View.GONE
                }
            } else {
                llSegReason.visibility = View.GONE
            }

            btnAction.text = if (seg.status == Status.EXPLAINED) "修改 / 清除说明" else "填写缺勤 / 请假说明"
            btnAction.setOnClickListener { showAbsenceDialog(seg) }
            llSegments.addView(item)
        }

        // 打卡记录
        llPunches.removeAllViews()
        tvNoPunch.visibility = if (r.punches.isEmpty()) View.VISIBLE else View.GONE
        val seenSlots = HashSet<Int>()
        for (p in r.punches) {
            val item = layoutInflater.inflate(R.layout.item_punch_detail, llPunches, false)
            val ivThumb = item.findViewById<ImageView>(R.id.ivThumb)
            val tvSlot = item.findViewById<TextView>(R.id.tvSlot)
            val tvInfo = item.findViewById<TextView>(R.id.tvInfo)
            val badge = item.findViewById<TextView>(R.id.tvBadge)
            val btnDelete = item.findViewById<TextView>(R.id.btnDelete)

            tvSlot.text = r.slotNames.getOrElse(p.slot) { "打卡" }
            val seg = r.segments.getOrNull(p.slot / 2)
            tvInfo.text = "${TimeU.hmOfDay(p.time)} · ${seg?.statusLabel ?: ""}"
            if (seg != null) tvInfo.setTextColor(statusStyle(seg.status).fg)
            val isDuplicate = !seenSlots.add(p.slot)
            if (p.source == "MANUAL") {
                badge.visibility = View.VISIBLE
                badge.text = "补录"
            } else if (isDuplicate) {
                badge.visibility = View.VISIBLE
                badge.text = "重复"
            }

            bindPunchThumb(ivThumb, p.photo) { path -> showPhotoDialog(path) }
            btnDelete.setOnClickListener { confirmDelete(p) }
            llPunches.addView(item)
        }
    }

    private fun showPhotoDialog(path: String) {
        if (!showFullscreenPhoto(this, path)) {
            Toast.makeText(this, "照片文件不存在", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(p: Punch) {
        val r = current ?: return
        AlertDialog.Builder(this)
            .setTitle("删除打卡记录")
            .setMessage("确定删除“${r.slotNames.getOrElse(p.slot) { "打卡" }} ${TimeU.hmOfDay(p.time)}”这条记录吗？")
            .setPositiveButton("删除") { _, _ ->
                app.repo.deletePunch(p.id)
                val photo = p.photo
                if (photo != null) {
                    try { File(photo).delete() } catch (_: Exception) {}
                }
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showAbsenceDialog(seg: SegmentResult) {
        val reasonList = listOf("事假", "病假", "年假", "调休", "公差", "其他")
        val twoSeg = (current?.segments?.size ?: 1) >= 2
        val otherSeg = if (seg.segment == 0) 1 else 0
        val existing = app.repo.getAbsence(dateStr, seg.segment)
        val otherExisting = if (twoSeg) app.repo.getAbsence(dateStr, otherSeg) else null
        val base = existing ?: otherExisting
        val ctx = this

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }

        // 行政班可选“半天（当前时段）”或“全天（上午段 + 下午段）”
        var rgScope: RadioGroup? = null
        var rbFull: RadioButton? = null
        if (twoSeg) {
            container.addView(TextView(ctx).apply {
                text = "填写范围"
                textSize = 12f
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                setPadding(0, dp(6), 0, dp(2))
            })
            val scopeGroup = RadioGroup(ctx)
            val rbHalf = RadioButton(ctx).apply {
                id = View.generateViewId()
                text = "半天（仅${seg.name}）"
                textSize = 15f
            }
            val rbAll = RadioButton(ctx).apply {
                id = View.generateViewId()
                text = "全天（${current?.segments?.joinToString(" + ") { it.name } ?: "上午段 + 下午段"}）"
                textSize = 15f
            }
            scopeGroup.addView(rbHalf)
            scopeGroup.addView(rbAll)
            val bothSame = existing != null && otherExisting != null &&
                existing.reason == otherExisting.reason && existing.note == otherExisting.note
            scopeGroup.check(if (bothSame) rbAll.id else rbHalf.id)
            rgScope = scopeGroup
            rbFull = rbAll
            container.addView(scopeGroup)
        }

        container.addView(TextView(ctx).apply {
            text = "请假 / 缺勤原因"
            textSize = 12f
            setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            setPadding(0, dp(10), 0, dp(2))
        })

        val rg = RadioGroup(this)
        for (s in reasonList) {
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = s
                tag = s
                textSize = 15f
            }
            rg.addView(rb)
        }
        val preReason = base?.reason ?: reasonList[0]
        for (i in 0 until rg.childCount) {
            val rb = rg.getChildAt(i) as RadioButton
            if (rb.tag == preReason) { rg.check(rb.id); break }
        }
        if (rg.checkedRadioButtonId == -1 && rg.childCount > 0) rg.check(rg.getChildAt(0).id)

        val label = TextView(this).apply {
            text = "备注（可选）"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@DayDetailActivity, R.color.text_secondary))
            setPadding(0, dp(10), 0, 0)
        }
        val et = EditText(this).apply {
            hint = "如：请假事由、时长等"
            textSize = 14f
            if (base != null) setText(base.note)
        }
        container.addView(rg)
        container.addView(label)
        container.addView(
            et,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val builder = AlertDialog.Builder(this)
            .setTitle(if (twoSeg) "填写缺勤 / 请假说明" else "${seg.name} · 填写说明")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                val rb = rg.findViewById<RadioButton>(rg.checkedRadioButtonId)
                val reason = rb?.tag as? String ?: reasonList[0]
                val note = et.text.toString().trim()
                val fullDay = twoSeg && rgScope?.checkedRadioButtonId == rbFull?.id
                if (fullDay) {
                    app.repo.saveAbsence(Absence(dateStr, 0, reason, note))
                    app.repo.saveAbsence(Absence(dateStr, 1, reason, note))
                } else {
                    app.repo.saveAbsence(Absence(dateStr, seg.segment, reason, note))
                }
                refresh()
            }
            .setNegativeButton("取消", null)

        val hasAny = existing != null || otherExisting != null
        if (hasAny) builder.setNeutralButton("清除说明", null)
        val dlg = builder.create()
        dlg.setOnShowListener {
            val neutral = dlg.getButton(AlertDialog.BUTTON_NEUTRAL)
            neutral?.setOnClickListener {
                val fullDay = twoSeg && rgScope?.checkedRadioButtonId == rbFull?.id
                if (fullDay) {
                    app.repo.deleteAbsence(dateStr, 0)
                    app.repo.deleteAbsence(dateStr, 1)
                } else {
                    app.repo.deleteAbsence(dateStr, seg.segment)
                }
                refresh()
                dlg.dismiss()
            }
        }
        dlg.show()
    }

    private fun showAddPunchDialog() {
        val r = current ?: return
        val labels = (0 until r.times.size).map {
            "${r.slotNames.getOrElse(it) { "打卡" }}（应 ${TimeU.slotTimeLabel(r.times, it)}）"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选择要补录的打卡点")
            .setItems(labels) { _, which -> pickTimeForSlot(which) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickTimeForSlot(slot: Int) {
        val r = current ?: return
        val t = r.times.getOrElse(slot) { 0 }
        TimePickerDialog(this, { _, h, m ->
            val chosen = h * 60 + m
            var dt = r.localDate.atStartOfDay().plusMinutes(chosen.toLong())
            if (slot % 2 == 1) {
                val inM = r.times.getOrElse(slot - 1) { 0 }
                if (chosen <= inM) dt = dt.plusDays(1)
            }
            val epoch = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            app.repo.addPunch(dateStr, slot, epoch, null, "MANUAL")
            Toast.makeText(this, "已补录：${r.slotNames.getOrElse(slot) { "打卡" }} ${TimeU.hm(chosen)}", Toast.LENGTH_SHORT).show()
            refresh()
        }, t / 60, t % 60, true).show()
    }

    private fun showWorkdayDialog() {
        val r = current ?: return
        val d = r.localDate
        val labels = arrayOf("设为工作日", "设为休息日", "恢复自动判断（按设置）")
        AlertDialog.Builder(this)
            .setTitle("${d.monthValue}月${d.dayOfMonth}日 · 调整工作日")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> app.repo.setOverride(DayOverride(dateStr, true))
                    1 -> app.repo.setOverride(DayOverride(dateStr, false))
                    2 -> app.repo.clearOverride(dateStr)
                }
                refresh()
            }
            .show()
    }
}