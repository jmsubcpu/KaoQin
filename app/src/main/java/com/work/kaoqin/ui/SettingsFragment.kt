package com.work.kaoqin.ui

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.HolidayManager
import com.work.kaoqin.core.Season
import com.work.kaoqin.core.SeasonSwitcher
import com.work.kaoqin.core.ShiftType
import com.work.kaoqin.core.Status
import com.work.kaoqin.core.TimeU
import com.work.kaoqin.data.BackupManager
import com.work.kaoqin.data.PhotoUsage
import com.work.kaoqin.data.Prefs
import com.work.kaoqin.data.WebDavAutoSync
import com.work.kaoqin.data.WebDavClient
import com.work.kaoqin.data.WebDavConfig
import com.work.kaoqin.data.WebDavFile
import java.net.URL
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date
import java.util.Locale

class SettingsFragment : Fragment(R.layout.fragment_settings) {

    private lateinit var app: App
    private lateinit var tgSeason: MaterialButtonToggleGroup
    private lateinit var tvAdminTimes: TextView
    private lateinit var tvDayTimes: TextView
    private lateinit var tvNightTimes: TextView
    private lateinit var tvDefaultShift: TextView
    private lateinit var swStatutory: SwitchMaterial
    private lateinit var llWeekdays: LinearLayout
    private val weekdayViews = ArrayList<TextView>()
    private lateinit var tvLateGrace: TextView
    private lateinit var tvEarlyGrace: TextView
    private lateinit var tvPunchBefore: TextView
    private lateinit var tvPunchAfter: TextView
    private lateinit var swCamera: SwitchMaterial
    private lateinit var tvHolidayInfo: TextView
    private lateinit var tvHolidayWarn: TextView
    private lateinit var tvHolidayStatus: TextView
    private lateinit var btnUpdateHoliday: MaterialButton
    private lateinit var btnImportHoliday: MaterialButton
    private lateinit var tvExportPath: TextView
    private lateinit var tvCustomName: TextView
    private lateinit var tvCustomTimes: TextView
    private lateinit var tvBackupStatus: TextView
    private lateinit var tvPhotoCleanStatus: TextView
    private lateinit var btnCleanPhotos: MaterialButton
    private lateinit var tvWebdavInfo: TextView
    private lateinit var tvWebdavAuto: TextView
    private lateinit var tvWebdavStatus: TextView
    private lateinit var btnWebdavConfig: MaterialButton
    private lateinit var btnWebdavBackup: MaterialButton
    private lateinit var btnWebdavRestore: MaterialButton

    private var binding = false
    private var updatingHoliday = false
    private var webdavBusy = false
    private var pendingCsvRange = "month"
    private var pendingCsvKind = "attendance"
    private var pendingCsvFallbackName = ""
    private var pendingAutoSyncMode: String? = null

    private val createBackupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) doExportBackup(uri)
    }

    private val openBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmImportBackup(uri)
    }

    private val openHolidayLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importHolidayFile(uri)
    }

    // 导出 CSV：弹出系统保存界面，由用户自行选择保存文件夹与文件名
    private val exportCsvLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) exportCsvToUri(uri)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        app = requireActivity().application as App

        tgSeason = view.findViewById(R.id.tgSeason)
        tvAdminTimes = view.findViewById(R.id.tvAdminTimes)
        tvDayTimes = view.findViewById(R.id.tvDayTimes)
        tvNightTimes = view.findViewById(R.id.tvNightTimes)
        tvDefaultShift = view.findViewById(R.id.tvDefaultShift)
        swStatutory = view.findViewById(R.id.swStatutory)
        llWeekdays = view.findViewById(R.id.llWeekdays)
        tvLateGrace = view.findViewById(R.id.tvLateGrace)
        tvEarlyGrace = view.findViewById(R.id.tvEarlyGrace)
        tvPunchBefore = view.findViewById(R.id.tvPunchBefore)
        tvPunchAfter = view.findViewById(R.id.tvPunchAfter)
        swCamera = view.findViewById(R.id.swCamera)
        tvHolidayInfo = view.findViewById(R.id.tvHolidayInfo)
        tvHolidayWarn = view.findViewById(R.id.tvHolidayWarn)
        tvHolidayStatus = view.findViewById(R.id.tvHolidayStatus)
        btnUpdateHoliday = view.findViewById(R.id.btnUpdateHoliday)
        btnImportHoliday = view.findViewById(R.id.btnImportHoliday)
        tvHolidayWarn.background = roundedBg(0xFFFDEED4.toInt(), 10f)
        tvExportPath = view.findViewById(R.id.tvExportPath)
        tvCustomName = view.findViewById(R.id.tvCustomName)
        tvCustomTimes = view.findViewById(R.id.tvCustomTimes)
        tvBackupStatus = view.findViewById(R.id.tvBackupStatus)
        tvPhotoCleanStatus = view.findViewById(R.id.tvPhotoCleanStatus)
        btnCleanPhotos = view.findViewById(R.id.btnCleanPhotos)
        tvWebdavInfo = view.findViewById(R.id.tvWebdavInfo)
        tvWebdavAuto = view.findViewById(R.id.tvWebdavAuto)
        tvWebdavStatus = view.findViewById(R.id.tvWebdavStatus)
        btnWebdavConfig = view.findViewById(R.id.btnWebdavConfig)
        btnWebdavBackup = view.findViewById(R.id.btnWebdavBackup)
        btnWebdavRestore = view.findViewById(R.id.btnWebdavRestore)
        tvExportPath.text = "点击后可选择保存文件夹和文件名"

        view.findViewById<View>(R.id.rowAdmin).setOnClickListener { showEditShiftDialog(ShiftType.ADMIN) }
        view.findViewById<View>(R.id.rowDay).setOnClickListener { showEditShiftDialog(ShiftType.DAY) }
        view.findViewById<View>(R.id.rowNight).setOnClickListener { showEditShiftDialog(ShiftType.NIGHT) }
        view.findViewById<View>(R.id.rowCustom).setOnClickListener { showEditCustomShiftDialog() }
        view.findViewById<View>(R.id.rowDefaultShift).setOnClickListener { showDefaultShiftDialog() }
        view.findViewById<View>(R.id.rowLateGrace).setOnClickListener { showGraceDialog(true) }
        view.findViewById<View>(R.id.rowEarlyGrace).setOnClickListener { showGraceDialog(false) }
        view.findViewById<View>(R.id.rowPunchBefore).setOnClickListener { showPunchWindowDialog(true) }
        view.findViewById<View>(R.id.rowPunchAfter).setOnClickListener { showPunchWindowDialog(false) }

        tgSeason.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || binding) return@addOnButtonCheckedListener
            val s = if (checkedId == R.id.btnWinter) Season.WINTER else Season.SUMMER
            if (s != app.prefs.season) {
                val msg = SeasonSwitcher.apply(s, app.repo, app.prefs)
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
            }
            refresh()
        }

        swStatutory.setOnCheckedChangeListener { _, checked ->
            if (!binding) {
                app.prefs.useStatutory = checked
                refreshHolidayInfo()
            }
        }
        swCamera.setOnCheckedChangeListener { _, checked ->
            if (!binding) app.prefs.cameraEnabled = checked
        }

        val names = listOf("一", "二", "三", "四", "五", "六", "日")
        for (i in 0..6) {
            val tv = TextView(requireContext())
            tv.text = names[i]
            tv.gravity = Gravity.CENTER
            tv.textSize = 13f
            val lp = LinearLayout.LayoutParams(0, dp(38), 1f)
            if (i < 6) lp.marginEnd = dp(4)
            tv.layoutParams = lp
            tv.setOnClickListener { toggleWeekday(i) }
            llWeekdays.addView(tv)
            weekdayViews.add(tv)
        }

        btnUpdateHoliday.setOnClickListener { updateHolidays() }
        btnImportHoliday.setOnClickListener {
            try {
                openHolidayLauncher.launch(arrayOf("*/*"))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "无法打开文件选择器：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        view.findViewById<View>(R.id.btnExport).setOnClickListener { showCsvExportDialog() }
        view.findViewById<View>(R.id.btnExportBackup).setOnClickListener {
            val name = "考勤打卡备份_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date()) + ".json"
            try {
                createBackupLauncher.launch(name)
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "无法打开文件选择器：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        view.findViewById<View>(R.id.btnImportBackup).setOnClickListener {
            try {
                openBackupLauncher.launch(arrayOf("*/*"))
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "无法打开文件选择器：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
        btnCleanPhotos.setOnClickListener { confirmCleanPhotos() }
        btnWebdavConfig.setOnClickListener { showWebdavConfigDialog() }
        btnWebdavBackup.setOnClickListener { startWebdavBackup() }
        btnWebdavRestore.setOnClickListener { startWebdavRestoreList() }
        tvWebdavAuto.setOnClickListener { showWebdavAutoSyncDialog() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun toggleWeekday(i: Int) {
        app.prefs.weeklyMask = app.prefs.weeklyMask xor (1 shl i)
        updateWeekdayViews()
    }

    private fun updateWeekdayViews() {
        val mask = app.prefs.weeklyMask
        for (i in weekdayViews.indices) {
            val selected = ((mask shr i) and 1) == 1
            val tv = weekdayViews[i]
            tv.background = roundedBg(if (selected) 0xFF2563EB.toInt() else 0xFFEEF2F7.toInt(), 8f)
            tv.setTextColor(if (selected) 0xFFFFFFFF.toInt() else 0xFF64748B.toInt())
        }
    }

    private fun refresh() {
        if (!isAdded) return

        binding = true
        tgSeason.check(if (app.prefs.season == Season.SUMMER) R.id.btnSummer else R.id.btnWinter)
        swStatutory.isChecked = app.prefs.useStatutory
        swCamera.isChecked = app.prefs.cameraEnabled
        binding = false

        tvAdminTimes.text = "夏  " + TimeU.timesSummary(ShiftType.ADMIN, app.prefs.getTimes(Season.SUMMER, ShiftType.ADMIN)) +
                "\n冬  " + TimeU.timesSummary(ShiftType.ADMIN, app.prefs.getTimes(Season.WINTER, ShiftType.ADMIN))
        tvDayTimes.text = "夏  " + TimeU.timesSummary(ShiftType.DAY, app.prefs.getTimes(Season.SUMMER, ShiftType.DAY)) +
                "\n冬  " + TimeU.timesSummary(ShiftType.DAY, app.prefs.getTimes(Season.WINTER, ShiftType.DAY))
        tvNightTimes.text = "夏  " + TimeU.timesSummary(ShiftType.NIGHT, app.prefs.getTimes(Season.SUMMER, ShiftType.NIGHT)) +
                "\n冬  " + TimeU.timesSummary(ShiftType.NIGHT, app.prefs.getTimes(Season.WINTER, ShiftType.NIGHT))

        if (app.prefs.customShiftEnabled) {
            tvCustomName.text = "${app.prefs.shiftNameOf(ShiftType.CUSTOM)} · ${app.prefs.customSlotCount} 次打卡"
            tvCustomTimes.text = "夏  " + TimeU.timesSummary(ShiftType.CUSTOM, app.prefs.getTimes(Season.SUMMER, ShiftType.CUSTOM)) +
                    "\n冬  " + TimeU.timesSummary(ShiftType.CUSTOM, app.prefs.getTimes(Season.WINTER, ShiftType.CUSTOM))
        } else {
            tvCustomName.text = "自定义班次 · 未启用"
            tvCustomTimes.text = "点按设置：班次名称、2 / 4 次打卡、夏冬上下班时间"
        }

        tvDefaultShift.text = app.prefs.shiftNameOf(app.prefs.defaultShift)
        updateWeekdayViews()
        tvLateGrace.text = "${app.prefs.lateGrace} 分钟 ›"
        tvEarlyGrace.text = "${app.prefs.earlyGrace} 分钟 ›"
        tvPunchBefore.text = "${app.prefs.punchBefore} 分钟 ›"
        tvPunchAfter.text = "${app.prefs.punchAfter} 分钟 ›"
        refreshHolidayInfo()
        refreshPhotoCleanStatus()
        refreshWebdavInfo()
    }

    private fun startOfTodayMillis(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun refreshPhotoCleanStatus() {
        if (!isAdded) return
        val usage = app.repo.getPastPhotoUsage(startOfTodayMillis())
        tvPhotoCleanStatus.text = if (usage.count == 0) {
            "今天以前没有可清理的照片"
        } else {
            "今天以前：${usage.count} 张照片，共 ${formatBytes(usage.bytes)}"
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes <= 0 -> "0 KB"
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.CHINA, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.CHINA, "%.2f MB", bytes / 1024.0 / 1024.0)
    }

    private fun confirmCleanPhotos() {
        val before = startOfTodayMillis()
        val usage = app.repo.getPastPhotoUsage(before)
        if (usage.count == 0) {
            AlertDialog.Builder(requireContext())
                .setTitle("清理过往打卡照片")
                .setMessage("今天以前没有可清理的打卡照片。\n\n今天的照片会保留，之后可以再来清理。")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        AlertDialog.Builder(requireContext())
            .setTitle("清理过往打卡照片")
            .setMessage("将删除今天以前的 ${usage.count} 张打卡照片（共 ${formatBytes(usage.bytes)}）。\n\n只删除照片，打卡记录、考勤统计和缺勤说明都会保留；今天的照片不受影响。")
            .setPositiveButton("删除照片") { _, _ -> doCleanPhotos(before) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun doCleanPhotos(before: Long) {
        if (!isAdded) return
        btnCleanPhotos.isEnabled = false
        tvPhotoCleanStatus.text = "正在清理…"
        val act = requireActivity()
        val repo = app.repo
        Thread {
            var result: PhotoUsage? = null
            var err: String? = null
            try {
                result = repo.deletePastPhotos(before)
            } catch (e: Exception) {
                err = e.message ?: e.javaClass.simpleName
            }
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                btnCleanPhotos.isEnabled = true
                val r = result
                if (r != null) {
                    Toast.makeText(requireContext(), "已清理 ${r.count} 张照片，释放 ${formatBytes(r.bytes)}", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(requireContext(), "清理失败：${err ?: "未知错误"}", Toast.LENGTH_LONG).show()
                }
                refreshPhotoCleanStatus()
            }
        }.start()
    }

    private fun refreshHolidayInfo() {
        val years = app.repo.getHolidayYears()
        val cnt = app.repo.countHolidays()
        tvHolidayInfo.text = if (years.isEmpty()) {
            "当前没有节假日数据，工作日将只按每周固定工作日判断。"
        } else {
            "当前数据覆盖：${years.joinToString("、") { "${it} 年" }}，共 $cnt 条（法定节假日 + 调休上班日）"
        }
        val warnings = ArrayList<String>()
        if (app.prefs.useStatutory) {
            val thisYear = LocalDate.now().year
            val nextYear = thisYear + 1
            if (thisYear !in years) {
                warnings.add("缺少 $thisYear 年节假日数据：该年暂按每周固定工作日判断，请点击下方在线更新或导入本地文件。")
            }
            if (nextYear !in years) {
                warnings.add("$nextYear 年节假日数据尚未更新（一般在前一年年底公布），到时可再来更新。")
            }
        }
        if (warnings.isEmpty()) {
            tvHolidayWarn.visibility = View.GONE
        } else {
            tvHolidayWarn.text = warnings.joinToString("\n")
            tvHolidayWarn.visibility = View.VISIBLE
        }
        if (tvHolidayStatus.text.isNullOrEmpty()) {
            val last = app.prefs.lastHolidayUpdate
            if (last > 0) {
                tvHolidayStatus.text = "上次在线更新：" + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(last))
            }
        }
    }

    // ---------------- 班次时间编辑 ----------------

    private fun makeCell(text: String, weight: Float, bold: Boolean, colorRes: Int): TextView {
        val ctx = requireContext()
        val tv = TextView(ctx)
        tv.text = text
        tv.textSize = 13f
        tv.setTextColor(ContextCompat.getColor(ctx, colorRes))
        if (bold) tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        return tv
    }

    private fun makeTimeButton(text: String): TextView {
        val ctx = requireContext()
        val tv = TextView(ctx)
        tv.text = text
        tv.gravity = Gravity.CENTER
        tv.textSize = 16f
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.setTextColor(0xFF2563EB.toInt())
        tv.background = roundedBg(0xFFE8F0FE.toInt(), 10f)
        tv.setPadding(0, dp(10), 0, dp(10))
        return tv
    }

    private fun showEditShiftDialog(shift: ShiftType) {
        val summer = app.prefs.getTimes(Season.SUMMER, shift).toMutableList()
        val winter = app.prefs.getTimes(Season.WINTER, shift).toMutableList()
        val ctx = requireContext()
        val ll = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(makeCell("时段", 1f, true, R.color.text_secondary))
        header.addView(makeCell("夏季时间", 1f, true, R.color.text_secondary))
        header.addView(makeCell("冬季时间", 1f, true, R.color.text_secondary))
        ll.addView(header)

        for (i in 0 until shift.slotCount) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            row.addView(makeCell(shift.slotName(i), 1f, false, R.color.text_primary))
            val bs = makeTimeButton(TimeU.hm(summer[i]))
            val bw = makeTimeButton(TimeU.hm(winter[i]))
            val lpS = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6); marginEnd = dp(3)
            }
            val lpW = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(3); marginEnd = dp(6)
            }
            row.addView(bs, lpS)
            row.addView(bw, lpW)
            bs.setOnClickListener {
                val m = summer[i]
                TimePickerDialog(ctx, { _, h, mi ->
                    summer[i] = h * 60 + mi
                    bs.text = TimeU.hm(summer[i])
                }, m / 60, m % 60, true).show()
            }
            bw.setOnClickListener {
                val m = winter[i]
                TimePickerDialog(ctx, { _, h, mi ->
                    winter[i] = h * 60 + mi
                    bw.text = TimeU.hm(winter[i])
                }, m / 60, m % 60, true).show()
            }
            ll.addView(row)
        }
        ll.addView(TextView(ctx).apply {
            text = "提示：长夜班下班时间早于上班时间时，自动视为次日；改完点“保存”才生效。"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(12), 0, 0)
        })

        AlertDialog.Builder(ctx)
            .setTitle("${shift.label} · 上下班时间")
            .setView(ll)
            .setPositiveButton("保存") { _, _ ->
                app.prefs.setTimes(Season.SUMMER, shift, summer)
                app.prefs.setTimes(Season.WINTER, shift, winter)
                // 当天已生成考勤快照且还没打卡的话，同步更新当天的时间
                val date = AttendanceCalc.currentAttendanceDate(app.prefs, app.repo)
                val ds = date.toString()
                val meta = app.repo.getDayMeta(ds)
                if (meta != null && meta.shift == shift && app.repo.getPunches(ds).isEmpty()) {
                    app.repo.saveDayMeta(meta.copy(times = app.prefs.getTimes(meta.season, shift)))
                }
                Toast.makeText(ctx, "已保存${shift.label}时间", Toast.LENGTH_SHORT).show()
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun shiftOptionLabel(prefs: Prefs, shift: ShiftType): String {
        return when (shift) {
            ShiftType.ADMIN -> "行政班（4 次打卡）"
            ShiftType.DAY -> "长白班（2 次打卡）"
            ShiftType.NIGHT -> "长夜班（2 次打卡，跨天）"
            ShiftType.CUSTOM -> {
                val cross = AttendanceCalc.isCrossDayShift(prefs.getTimes(prefs.season, shift))
                "${prefs.shiftNameOf(shift)}（${prefs.slotCountOf(shift)} 次打卡${if (cross) "，跨天" else ""}）"
            }
        }
    }

    private fun showDefaultShiftDialog() {
        val prefs = app.prefs
        val shifts = prefs.selectableShifts().toMutableList()
        if (prefs.defaultShift !in shifts) shifts.add(prefs.defaultShift)
        val labels = shifts.map { shiftOptionLabel(prefs, it) }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("默认班次")
            .setSingleChoiceItems(labels, shifts.indexOf(prefs.defaultShift)) { d, which ->
                d.dismiss()
                val ns = shifts[which]
                prefs.defaultShift = ns
                Toast.makeText(
                    requireContext(),
                    "默认班次已设为${prefs.shiftNameOf(ns)}；当天要换班次可在首页切换",
                    Toast.LENGTH_SHORT
                ).show()
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 自定义班次 ----------------

    private fun hintText(ctx: android.content.Context, text: String): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 12f
        setTextColor(Color.parseColor("#94A3B8"))
        setPadding(0, dp(6), 0, 0)
    }

    private fun fieldLabel(ctx: android.content.Context, text: String): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
        setPadding(0, dp(12), 0, dp(2))
    }

    private fun showEditCustomShiftDialog() {
        val ctx = requireContext()
        val prefs = app.prefs
        val scroll = ScrollView(ctx)
        val ll = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        val swEnable = SwitchMaterial(ctx).apply {
            text = "启用自定义班次"
            textSize = 14f
            isChecked = prefs.customShiftEnabled
        }
        ll.addView(swEnable)
        ll.addView(hintText(ctx, "启用后，可在“默认班次”和首页“切换班次”里选择它；关闭后已有历史记录仍会保留并正常显示。"))

        ll.addView(fieldLabel(ctx, "班次名称"))
        val etName = EditText(ctx).apply {
            hint = "如：早班 / 门卫班"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setText(prefs.shiftNameOf(ShiftType.CUSTOM))
        }
        ll.addView(etName)

        ll.addView(fieldLabel(ctx, "每天打卡次数"))
        val rg = RadioGroup(ctx).apply { orientation = RadioGroup.HORIZONTAL }
        val rb2 = RadioButton(ctx).apply { id = View.generateViewId(); text = "2 次（上下班）"; textSize = 13f }
        val rb4 = RadioButton(ctx).apply { id = View.generateViewId(); text = "4 次（上午 / 下午）"; textSize = 13f }
        rg.addView(rb2)
        rg.addView(rb4)
        if (prefs.customSlotCount == 4) rb4.isChecked = true else rb2.isChecked = true
        ll.addView(rg)

        val adminNames = listOf("上午上班", "上午下班", "下午上班", "下午下班")
        val curNames = prefs.customSlotNames
        val names = (0 until 4).map { curNames.getOrElse(it) { adminNames[it] } }.toMutableList()
        val curS = prefs.getTimes(Season.SUMMER, ShiftType.CUSTOM)
        val curW = prefs.getTimes(Season.WINTER, ShiftType.CUSTOM)
        val defS = Prefs.defaultTimes(Season.SUMMER, ShiftType.ADMIN)
        val defW = Prefs.defaultTimes(Season.WINTER, ShiftType.ADMIN)
        val summer = (0 until 4).map { curS.getOrElse(it) { defS[it] } }.toMutableList()
        val winter = (0 until 4).map { curW.getOrElse(it) { defW[it] } }.toMutableList()

        ll.addView(fieldLabel(ctx, "打卡点与夏 / 冬时间"))
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(makeCell("打卡点名称", 1.35f, true, R.color.text_secondary))
        header.addView(makeCell("夏季", 0.85f, true, R.color.text_secondary))
        header.addView(makeCell("冬季", 0.85f, true, R.color.text_secondary))
        ll.addView(header)

        val rowViews = ArrayList<View>()
        val nameEdits = ArrayList<EditText>()
        for (i in 0 until 4) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, 0)
            }
            val et = EditText(ctx).apply {
                textSize = 13f
                inputType = InputType.TYPE_CLASS_TEXT
                setSingleLine(true)
                hint = "打卡点${i + 1}"
                setText(names[i])
            }
            row.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f))
            val bs = makeTimeButton(TimeU.hm(summer[i]))
            val bw = makeTimeButton(TimeU.hm(winter[i]))
            bs.textSize = 14f
            bw.textSize = 14f
            row.addView(bs, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f).apply {
                marginStart = dp(4); marginEnd = dp(2)
            })
            row.addView(bw, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f).apply {
                marginStart = dp(2); marginEnd = dp(2)
            })
            bs.setOnClickListener {
                val m = summer[i]
                TimePickerDialog(ctx, { _, h, mi ->
                    summer[i] = h * 60 + mi
                    bs.text = TimeU.hm(summer[i])
                }, m / 60, m % 60, true).show()
            }
            bw.setOnClickListener {
                val m = winter[i]
                TimePickerDialog(ctx, { _, h, mi ->
                    winter[i] = h * 60 + mi
                    bw.text = TimeU.hm(winter[i])
                }, m / 60, m % 60, true).show()
            }
            rowViews.add(row)
            nameEdits.add(et)
            ll.addView(row)
        }

        fun applyCountUi() {
            val four = rb4.isChecked
            rowViews[2].visibility = if (four) View.VISIBLE else View.GONE
            rowViews[3].visibility = if (four) View.VISIBLE else View.GONE
        }
        applyCountUi()
        rg.setOnCheckedChangeListener { _, _ -> applyCountUi() }

        ll.addView(hintText(ctx, "2 次：上班、下班各一次，整段算“全天”；4 次：上午段、下午段两个时段。下班时间早于上班时间时自动视为次日（可做夜班）。"))

        scroll.addView(ll)

        AlertDialog.Builder(ctx)
            .setTitle("自定义班次")
            .setView(scroll)
            .setPositiveButton("保存") { _, _ ->
                val enabled = swEnable.isChecked
                val name = etName.text.toString().trim().ifBlank { "自定义班次" }
                val count = if (rb4.isChecked) 4 else 2
                val allNames = (0 until 4).map { i ->
                    nameEdits[i].text.toString().trim().ifBlank { adminNames[i] }
                }
                prefs.customShiftName = name
                prefs.customSlotCount = count
                prefs.customSlotNames = allNames
                prefs.setTimes(Season.SUMMER, ShiftType.CUSTOM, summer.take(count))
                prefs.setTimes(Season.WINTER, ShiftType.CUSTOM, winter.take(count))
                prefs.customShiftEnabled = enabled

                var extra = ""
                if (!enabled && prefs.defaultShift == ShiftType.CUSTOM) {
                    prefs.defaultShift = ShiftType.ADMIN
                    extra = "；默认班次已改回行政班"
                }
                val date = AttendanceCalc.currentAttendanceDate(prefs, app.repo)
                val ds = date.toString()
                val meta = app.repo.getDayMeta(ds)
                if (meta != null && meta.shift == ShiftType.CUSTOM && app.repo.getPunches(ds).isEmpty()) {
                    app.repo.saveDayMeta(meta.copy(times = prefs.getTimes(meta.season, ShiftType.CUSTOM)))
                }
                Toast.makeText(ctx, "已保存自定义班次$extra", Toast.LENGTH_SHORT).show()
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 备份导出 / 导入 ----------------

    private fun doExportBackup(uri: Uri) {
        if (!isAdded) return
        tvBackupStatus.text = "正在导出备份…"
        val ctx = requireActivity().applicationContext
        Thread {
            val result = try {
                val json = BackupManager.buildJson(ctx, app.repo, app.prefs)
                ctx.contentResolver.openOutputStream(uri, "wt")?.use { os ->
                    os.write(json.toByteArray(Charsets.UTF_8))
                    os.flush()
                } ?: throw IllegalStateException("无法写入目标文件")
                val kb = (json.toByteArray(Charsets.UTF_8).size / 1024).coerceAtLeast(1)
                "备份已导出（约 ${kb} KB）"
            } catch (e: Exception) {
                "导出失败：${e.message ?: e.javaClass.simpleName}"
            }
            if (!isAdded) return@Thread
            requireActivity().runOnUiThread {
                if (!isAdded) return@runOnUiThread
                tvBackupStatus.text = result
                Toast.makeText(requireContext(), result, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun confirmImportBackup(uri: Uri) {
        AlertDialog.Builder(requireContext())
            .setTitle("导入备份")
            .setMessage("导入会覆盖当前全部打卡记录、照片、缺勤说明、班次与设置，且不能撤销。\n\n确定用这个文件恢复吗？")
            .setPositiveButton("确定导入") { _, _ -> doImportBackup(uri) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun doImportBackup(uri: Uri) {
        if (!isAdded) return
        tvBackupStatus.text = "正在导入备份…"
        val ctx = requireActivity().applicationContext
        Thread {
            val result = try {
                val text = try {
                    val ins = ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("无法读取所选文件")
                    ins.use { input ->
                        val bos = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        var total = 0
                        while (true) {
                            val r = input.read(buf)
                            if (r < 0) break
                            total += r
                            if (total > 60_000_000) throw IllegalStateException("文件过大，不是考勤备份")
                            bos.write(buf, 0, r)
                        }
                        bos.toString("UTF-8")
                    }
                } catch (e: IllegalStateException) {
                    throw e
                }
                BackupManager.restore(ctx, app.repo, app.prefs, text)
                // 导入的是旧版备份时，也把行政班旧默认时间迁移到 v1.4 的新默认时间
                if (app.prefs.migrateAdminDefaults()) {
                    app.repo.migrateAdminTimes(
                        LocalDate.now().toString(),
                        listOf(510, 720, 870, 1080), listOf(510, 720, 840, 1050),
                        app.prefs.getTimes(Season.SUMMER, ShiftType.ADMIN),
                        app.prefs.getTimes(Season.WINTER, ShiftType.ADMIN)
                    )
                }
                null
            } catch (e: Exception) {
                "导入失败：${e.message ?: e.javaClass.simpleName}"
            }
            if (!isAdded) return@Thread
            requireActivity().runOnUiThread {
                if (!isAdded) return@runOnUiThread
                if (result == null) {
                    tvBackupStatus.text = "备份已导入，全部数据已恢复"
                    Toast.makeText(requireContext(), "备份导入成功", Toast.LENGTH_LONG).show()
                    refresh()
                } else {
                    tvBackupStatus.text = result
                    Toast.makeText(requireContext(), result, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    // ---------------- WebDAV 网盘备份 ----------------

    private fun refreshWebdavInfo() {
        if (!isAdded) return
        val prefs = app.prefs
        val url = prefs.webdavUrl
        if (url.isBlank()) {
            tvWebdavInfo.text = "尚未配置 WebDAV 网盘"
        } else {
            val host = try {
                val u = if (url.startsWith("http://", true) || url.startsWith("https://", true)) url else "https://$url"
                URL(u).host ?: url
            } catch (_: Exception) {
                url
            }
            val dir = prefs.webdavDir.trim().trim('/')
            tvWebdavInfo.text = "服务器：$host · 目录：${dir.ifBlank { "根目录" }}"
        }
        val last = prefs.webdavLastBackupAt
        if (!webdavBusy) {
            tvWebdavStatus.text = if (last > 0) {
                "上次备份：" + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(last))
            } else {
                "还没有备份到网盘"
            }
        }
        val mode = prefs.webdavAutoSync
        val modeLabel = when (mode) {
            Prefs.WEBDAV_SYNC_DAY -> "每天一次"
            Prefs.WEBDAV_SYNC_WEEK -> "每周一次"
            Prefs.WEBDAV_SYNC_MONTH -> "每月一次"
            else -> "关闭"
        }
        val autoExtra = if (mode == Prefs.WEBDAV_SYNC_OFF) {
            ""
        } else {
            val lastAuto = prefs.webdavLastAutoSyncAt
            val err = prefs.webdavLastAutoSyncError
            when {
                err.isNotBlank() -> " · 上次失败：$err"
                lastAuto > 0 -> " · 上次 " + SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(lastAuto))
                else -> ""
            }
        }
        tvWebdavAuto.text = "自动同步：$modeLabel$autoExtra  ›"
        val enabled = !webdavBusy
        btnWebdavConfig.isEnabled = enabled
        btnWebdavBackup.isEnabled = enabled
        btnWebdavRestore.isEnabled = enabled
    }

    private fun setWebdavBusy(busy: Boolean) {
        webdavBusy = busy
        if (!isAdded) return
        val enabled = !busy
        btnWebdavConfig.isEnabled = enabled
        btnWebdavBackup.isEnabled = enabled
        btnWebdavRestore.isEnabled = enabled
    }

    private fun showWebdavConfigDialog() {
        if (webdavBusy) return
        val ctx = requireContext()
        val prefs = app.prefs
        val scroll = ScrollView(ctx)
        val ll = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        ll.addView(fieldLabel(ctx, "服务器地址"))
        val etUrl = EditText(ctx).apply {
            hint = "https://dav.jianguoyun.com/dav/"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(prefs.webdavUrl)
        }
        ll.addView(etUrl)

        ll.addView(fieldLabel(ctx, "账号"))
        val etUser = EditText(ctx).apply {
            hint = "账号或邮箱"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setText(prefs.webdavUser)
        }
        ll.addView(etUser)

        ll.addView(fieldLabel(ctx, "密码"))
        val etPass = EditText(ctx).apply {
            hint = "密码或应用专用密码"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setText(prefs.webdavPassword)
        }
        ll.addView(etPass)

        ll.addView(fieldLabel(ctx, "保存目录"))
        val etDir = EditText(ctx).apply {
            hint = "留空则直接保存在服务器地址下"
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setText(prefs.webdavDir)
        }
        ll.addView(etDir)

        ll.addView(hintText(ctx, "支持坚果云、Nextcloud 等 WebDAV 网盘；坚果云请填写应用密码。保存目录会自动创建，可留空直接保存在服务器地址下。账号和密码只保存在本机，不会写入备份文件。"))

        scroll.addView(ll)
        val dialog = AlertDialog.Builder(ctx)
            .setTitle("WebDAV 网盘设置")
            .setView(scroll)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消") { d, _ ->
                pendingAutoSyncMode = null
                d.dismiss()
            }
            .setNeutralButton("测试连接", null)
            .create()
        dialog.setOnCancelListener { pendingAutoSyncMode = null }
        dialog.show()

        fun readConfig(): WebDavConfig = WebDavConfig(
            serverUrl = etUrl.text.toString().trim(),
            username = etUser.text.toString().trim(),
            password = etPass.text.toString(),
            directory = etDir.text.toString().trim()
        )

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val cfg = readConfig()
            val err = cfg.validate()
            if (err != null) {
                Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.webdavUrl = cfg.normalizedServerUrl()
            prefs.webdavUser = cfg.username
            prefs.webdavPassword = cfg.password
            prefs.webdavDir = cfg.directory
            val pendingMode = pendingAutoSyncMode
            pendingAutoSyncMode = null
            if (pendingMode != null && pendingMode != Prefs.WEBDAV_SYNC_OFF) {
                prefs.webdavAutoSync = pendingMode
                try { WebDavAutoSync.schedule(ctx, pendingMode) } catch (_: Exception) { }
                val label = when (pendingMode) {
                    Prefs.WEBDAV_SYNC_DAY -> "每天一次"
                    Prefs.WEBDAV_SYNC_WEEK -> "每周一次"
                    Prefs.WEBDAV_SYNC_MONTH -> "每月一次"
                    else -> ""
                }
                Toast.makeText(ctx, "已保存 WebDAV 设置并开启自动同步：$label", Toast.LENGTH_SHORT).show()
            } else {
                if (prefs.webdavAutoSync != Prefs.WEBDAV_SYNC_OFF) {
                    try { WebDavAutoSync.schedule(ctx, prefs.webdavAutoSync) } catch (_: Exception) { }
                }
                Toast.makeText(ctx, "已保存 WebDAV 设置", Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
            refreshWebdavInfo()
        }

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val cfg = readConfig()
            val err = cfg.validate()
            if (err != null) {
                Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val btnTest = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            val btnSave = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            btnTest.isEnabled = false
            btnSave.isEnabled = false
            btnTest.text = "正在测试…"
            val act = requireActivity()
            Thread {
                val msg = try {
                    WebDavClient.testConnection(cfg)
                    "连接成功"
                } catch (e: Exception) {
                    "连接失败：${e.message ?: "未知错误"}"
                }
                act.runOnUiThread {
                    if (!isAdded || !dialog.isShowing) return@runOnUiThread
                    btnTest.isEnabled = true
                    btnTest.text = "测试连接"
                    btnSave.isEnabled = true
                    Toast.makeText(act.applicationContext, msg, Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    private fun showWebdavAutoSyncDialog() {
        if (webdavBusy) return
        val ctx = requireContext()
        val modes = listOf(
            Prefs.WEBDAV_SYNC_OFF to "关闭",
            Prefs.WEBDAV_SYNC_DAY to "每天一次",
            Prefs.WEBDAV_SYNC_WEEK to "每周一次",
            Prefs.WEBDAV_SYNC_MONTH to "每月一次"
        )
        val current = modes.indexOfFirst { it.first == app.prefs.webdavAutoSync }.let { if (it < 0) 0 else it }
        AlertDialog.Builder(ctx)
            .setTitle("WebDAV 自动同步")
            .setSingleChoiceItems(modes.map { it.second }.toTypedArray(), current) { dialog, which ->
                val mode = modes[which].first
                if (mode != Prefs.WEBDAV_SYNC_OFF) {
                    val cfg = app.prefs.webdavConfig()
                    if (cfg.validate() != null) {
                        dialog.dismiss()
                        pendingAutoSyncMode = mode
                        Toast.makeText(ctx, "请先配置 WebDAV 网盘", Toast.LENGTH_SHORT).show()
                        showWebdavConfigDialog()
                        return@setSingleChoiceItems
                    }
                }
                app.prefs.webdavAutoSync = mode
                try {
                    WebDavAutoSync.schedule(ctx, mode)
                } catch (e: Exception) {
                    Toast.makeText(ctx, "设置自动同步失败：${e.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                }
                dialog.dismiss()
                refreshWebdavInfo()
                val label = modes[which].second
                val msg = if (mode == Prefs.WEBDAV_SYNC_OFF) "已关闭自动同步" else "已开启自动同步：$label"
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun ensureWebdavConfigured(): WebDavConfig? {
        val cfg = app.prefs.webdavConfig()
        val err = cfg.validate()
        if (err != null) {
            Toast.makeText(requireContext(), "请先配置 WebDAV 网盘", Toast.LENGTH_SHORT).show()
            showWebdavConfigDialog()
            return null
        }
        return cfg
    }

    private fun startWebdavBackup() {
        if (webdavBusy) return
        val cfg = ensureWebdavConfigured() ?: return
        setWebdavBusy(true)
        tvWebdavStatus.text = "正在备份到网盘…"
        val act = requireActivity()
        val ctx = act.applicationContext
        val repo = app.repo
        val prefs = app.prefs
        Thread {
            var okMsg: String? = null
            var errMsg: String? = null
            try {
                val json = BackupManager.buildJson(ctx, repo, prefs)
                val fileName = "kaoqin-backup-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date()) + ".json"
                val bytes = json.toByteArray(Charsets.UTF_8)
                WebDavClient.upload(cfg, fileName, bytes)
                prefs.webdavLastBackupAt = System.currentTimeMillis()
                prefs.webdavLastBackupName = fileName
                val kb = (bytes.size / 1024).coerceAtLeast(1)
                okMsg = "已备份到网盘（约 ${kb} KB）"
            } catch (e: Exception) {
                errMsg = e.message ?: e.javaClass.simpleName
            }
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                setWebdavBusy(false)
                refreshWebdavInfo()
                val ok = okMsg
                if (ok != null) {
                    tvWebdavStatus.text = ok
                    Toast.makeText(requireContext(), ok, Toast.LENGTH_LONG).show()
                } else {
                    val msg = "备份失败：${errMsg ?: "未知错误"}"
                    tvWebdavStatus.text = msg
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun startWebdavRestoreList() {
        if (webdavBusy) return
        val cfg = ensureWebdavConfigured() ?: return
        setWebdavBusy(true)
        tvWebdavStatus.text = "正在读取网盘备份列表…"
        val act = requireActivity()
        Thread {
            var files: List<WebDavFile>? = null
            var errMsg: String? = null
            try {
                files = WebDavClient.listBackups(cfg)
            } catch (e: Exception) {
                errMsg = e.message ?: e.javaClass.simpleName
            }
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                setWebdavBusy(false)
                refreshWebdavInfo()
                val list = files
                if (list == null) {
                    val msg = "读取备份列表失败：${errMsg ?: "未知错误"}"
                    tvWebdavStatus.text = msg
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                } else if (list.isEmpty()) {
                    tvWebdavStatus.text = "网盘里还没有备份文件"
                    Toast.makeText(requireContext(), "网盘里还没有备份文件，请先备份", Toast.LENGTH_LONG).show()
                } else {
                    tvWebdavStatus.text = "网盘里共有 ${list.size} 个备份"
                    showWebdavBackupList(cfg, list)
                }
            }
        }.start()
    }

    private fun showWebdavBackupList(cfg: WebDavConfig, files: List<WebDavFile>) {
        val labels = files.map { webdavFileLabel(it) }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("从网盘恢复")
            .setItems(labels) { _, which -> confirmWebdavRestore(cfg, files[which]) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun webdavBackupTime(name: String): String? {
        val m = Regex("""kaoqin-backup-(\d{4})(\d{2})(\d{2})-(\d{2})(\d{2})(\d{2})\.json""").matchEntire(name) ?: return null
        val g = m.groupValues
        return "${g[1]}-${g[2]}-${g[3]} ${g[4]}:${g[5]}:${g[6]}"
    }

    private fun webdavFileLabel(file: WebDavFile): String {
        val time = webdavBackupTime(file.name) ?: file.name
        return if (file.size > 0) "$time · ${formatBytes(file.size)}" else time
    }

    private fun confirmWebdavRestore(cfg: WebDavConfig, file: WebDavFile) {
        val label = webdavBackupTime(file.name) ?: file.name
        AlertDialog.Builder(requireContext())
            .setTitle("从网盘恢复")
            .setMessage("将用网盘备份（$label）覆盖当前全部打卡记录、照片、缺勤说明、班次与设置，且不能撤销。\n\n确定恢复吗？")
            .setPositiveButton("确定恢复") { _, _ -> doWebdavRestore(cfg, file) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun doWebdavRestore(cfg: WebDavConfig, file: WebDavFile) {
        if (webdavBusy) return
        setWebdavBusy(true)
        tvWebdavStatus.text = "正在从网盘恢复…"
        val act = requireActivity()
        val ctx = act.applicationContext
        val repo = app.repo
        val prefs = app.prefs
        Thread {
            var ok = false
            var errMsg: String? = null
            try {
                val text = WebDavClient.download(cfg, file.name)
                val err = BackupManager.restore(ctx, repo, prefs, text)
                if (err != null) throw IllegalStateException(err)
                // 恢复的是旧版备份时，也把行政班旧默认时间迁移到当前默认时间
                if (prefs.migrateAdminDefaults()) {
                    repo.migrateAdminTimes(
                        LocalDate.now().toString(),
                        listOf(510, 720, 870, 1080), listOf(510, 720, 840, 1050),
                        prefs.getTimes(Season.SUMMER, ShiftType.ADMIN),
                        prefs.getTimes(Season.WINTER, ShiftType.ADMIN)
                    )
                }
                ok = true
            } catch (e: Exception) {
                errMsg = e.message ?: e.javaClass.simpleName
            }
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                setWebdavBusy(false)
                refresh()
                if (ok) {
                    tvWebdavStatus.text = "已从网盘恢复：${webdavBackupTime(file.name) ?: file.name}"
                    Toast.makeText(requireContext(), "网盘备份恢复成功", Toast.LENGTH_LONG).show()
                } else {
                    val msg = "恢复失败：${errMsg ?: "未知错误"}"
                    tvWebdavStatus.text = msg
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun showGraceDialog(isLate: Boolean) {
        val cur = if (isLate) app.prefs.lateGrace else app.prefs.earlyGrace
        showMinutesDialog(
            title = if (isLate) "迟到宽限（分钟）" else "早退宽限（分钟）",
            cur = cur,
            max = 120,
            hintText = "分钟（0–120）"
        ) { v ->
            if (isLate) app.prefs.lateGrace = v else app.prefs.earlyGrace = v
        }
    }

    private fun showPunchWindowDialog(isBefore: Boolean) {
        val cur = if (isBefore) app.prefs.punchBefore else app.prefs.punchAfter
        showMinutesDialog(
            title = if (isBefore) "提前打卡上限（分钟）" else "延后打卡上限（分钟）",
            cur = cur,
            max = 360,
            hintText = "分钟（0–360），默认 60"
        ) { v ->
            if (isBefore) app.prefs.punchBefore = v else app.prefs.punchAfter = v
        }
    }

    private fun showMinutesDialog(title: String, cur: Int, max: Int, hintText: String, apply: (Int) -> Unit) {
        val ctx = requireContext()
        val input = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(cur.toString())
            hint = hintText
            setSelection(text.length)
        }
        val wrap = LinearLayout(ctx).apply { setPadding(dp(20), dp(8), dp(20), 0) }
        wrap.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("保存") { _, _ ->
                val v = input.text.toString().trim().toIntOrNull() ?: cur
                val clamped = v.coerceIn(0, max)
                apply(clamped)
                Toast.makeText(ctx, "已设为 $clamped 分钟", Toast.LENGTH_SHORT).show()
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 节假日更新 ----------------

    private fun updateHolidays() {
        if (updatingHoliday) return
        updatingHoliday = true
        btnUpdateHoliday.isEnabled = false
        btnImportHoliday.isEnabled = false
        tvHolidayStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary))
        tvHolidayStatus.text = "正在联网更新，请稍候…"
        val year = LocalDate.now().year
        val years = listOf(year - 1, year, year + 1)
        val act = requireActivity()
        val repo = app.repo
        val prefs = app.prefs
        Thread {
            var msg: String
            var colorRes = R.color.primary
            try {
                val res = HolidayManager.updateFromNetwork(years, repo, prefs)
                msg = res.summaryText()
                if (res.failed.isNotEmpty()) {
                    colorRes = if (res.hasUpdates) R.color.warn else R.color.danger
                }
            } catch (e: Exception) {
                msg = "更新失败：${e.message ?: e.javaClass.simpleName}"
                colorRes = R.color.danger
            }
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                updatingHoliday = false
                btnUpdateHoliday.isEnabled = true
                btnImportHoliday.isEnabled = true
                tvHolidayStatus.setTextColor(ContextCompat.getColor(requireContext(), colorRes))
                tvHolidayStatus.text = msg
                refreshHolidayInfo()
            }
        }.start()
    }

    private fun importHolidayFile(uri: Uri) {
        if (updatingHoliday) return
        updatingHoliday = true
        btnUpdateHoliday.isEnabled = false
        btnImportHoliday.isEnabled = false
        tvHolidayStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary))
        tvHolidayStatus.text = "正在读取节假日文件…"
        val act = requireActivity()
        val resolver = act.applicationContext.contentResolver
        val repo = app.repo
        Thread {
            var okMsg: String? = null
            var errMsg: String? = null
            try {
                val ins = resolver.openInputStream(uri) ?: throw IllegalStateException("无法读取所选文件")
                val text = ins.use { input ->
                    val bos = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val r = input.read(buf)
                        if (r < 0) break
                        total += r
                        if (total > 5_000_000) throw IllegalStateException("文件过大，不是节假日数据")
                        bos.write(buf, 0, r)
                    }
                    bos.toString("UTF-8")
                }
                okMsg = HolidayManager.importFromJson(text, repo)
            } catch (e: Exception) {
                errMsg = e.message ?: e.javaClass.simpleName
            }
            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                updatingHoliday = false
                btnUpdateHoliday.isEnabled = true
                btnImportHoliday.isEnabled = true
                val ok = okMsg
                if (ok != null) {
                    tvHolidayStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.primary))
                    tvHolidayStatus.text = ok
                    Toast.makeText(requireContext(), ok, Toast.LENGTH_LONG).show()
                    refreshHolidayInfo()
                } else {
                    val msg = errMsg ?: "未知错误"
                    tvHolidayStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.danger))
                    tvHolidayStatus.text = "导入失败：$msg"
                    AlertDialog.Builder(requireContext())
                        .setTitle("导入失败")
                        .setMessage(msg)
                        .setPositiveButton("知道了", null)
                        .show()
                }
            }
        }.start()
    }

    // ---------------- 导出 CSV（保存到用户选择的文件夹） ----------------

    private data class CsvExportResult(val uri: Uri, val fileName: String)

    private fun showCsvExportDialog() {
        val ctx = requireContext()
        val now = YearMonth.now()
        val ll = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        ll.addView(fieldLabel(ctx, "导出范围"))
        val rgRange = RadioGroup(ctx).apply { orientation = LinearLayout.VERTICAL }
        val rbMonth = RadioButton(ctx).apply {
            id = View.generateViewId()
            text = "本月（${now.year}年${now.monthValue}月）"
            textSize = 14f
            isChecked = true
        }
        val rbAll = RadioButton(ctx).apply {
            id = View.generateViewId()
            text = "全部"
            textSize = 14f
        }
        rgRange.addView(rbMonth)
        rgRange.addView(rbAll)
        ll.addView(rgRange)

        ll.addView(fieldLabel(ctx, "导出内容"))
        val rgKind = RadioGroup(ctx).apply { orientation = LinearLayout.VERTICAL }
        val rbAttendance = RadioButton(ctx).apply {
            id = View.generateViewId()
            text = "考勤记录"
            textSize = 14f
            isChecked = true
        }
        val rbExplain = RadioButton(ctx).apply {
            id = View.generateViewId()
            text = "情况说明"
            textSize = 14f
        }
        rgKind.addView(rbAttendance)
        rgKind.addView(rbExplain)
        ll.addView(rgKind)
        ll.addView(hintText(ctx, "考勤记录包含每天各时段的上下班时间、状态与工时；情况说明按月分组，列出半天 / 全天、星期、原因和备注。"))

        val dialog = AlertDialog.Builder(ctx)
            .setTitle("导出数据")
            .setView(ll)
            .setPositiveButton("导出", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val range = if (rgRange.checkedRadioButtonId == rbAll.id) "all" else "month"
            val kind = if (rgKind.checkedRadioButtonId == rbExplain.id) "explain" else "attendance"
            val fileName = when {
                kind == "explain" && range == "all" -> "情况说明_全部.csv"
                kind == "explain" -> "情况说明_$now.csv"
                range == "all" -> "考勤记录_全部.csv"
                else -> "考勤记录_$now.csv"
            }
            dialog.dismiss()
            pendingCsvRange = range
            pendingCsvKind = kind
            pendingCsvFallbackName = fileName
            try {
                exportCsvLauncher.launch(fileName)
            } catch (e: Exception) {
                Toast.makeText(ctx, "无法打开文件保存界面：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun csv(s: String?): String {
        val v = s ?: ""
        return if (v.contains(',') || v.contains('"') || v.contains('\n')) {
            "\"" + v.replace("\"", "\"\"") + "\""
        } else v
    }

    private fun buildAttendanceCsv(all: Boolean): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("日期,星期,班次,季节,是否工作日,当日状态,时段,应上班,实际上班,应下班,实际下班,时段状态,迟到(分钟),早退(分钟),工时(小时),加班(分钟),缺勤/请假原因,备注\r\n")
        if (all) {
            val end = YearMonth.now()
            var start = app.repo.getEarliestRecordDate()?.let {
                try { YearMonth.from(LocalDate.parse(it)) } catch (_: Exception) { null }
            } ?: end
            if (start.isAfter(end)) start = end
            var m = start
            while (!m.isAfter(end)) {
                appendAttendanceMonthCsv(sb, m)
                m = m.plusMonths(1)
            }
        } else {
            appendAttendanceMonthCsv(sb, YearMonth.now())
        }
        return sb.toString()
    }

    private fun appendAttendanceMonthCsv(sb: StringBuilder, ym: YearMonth) {
        val data = AttendanceCalc.monthData(ym, app.repo, app.prefs)
        for (r in data.days) {
            if (r.isFuture) continue
            if (!r.workday.isWorkday && r.punches.isEmpty()) continue
            for (seg in r.segments) {
                val inStr = seg.inTime?.let { TimeU.hmOfDay(it) } ?: ""
                val outStr = seg.outTime?.let { TimeU.hmOfDay(it) } ?: ""
                val hours = String.format(Locale.CHINA, "%.2f", seg.workMin / 60.0)
                val fields = listOf(
                    r.date,
                    TimeU.weekCn(r.localDate),
                    r.shiftName,
                    r.season.label,
                    if (r.workday.isWorkday) "是" else "否",
                    r.dayLabel,
                    seg.name,
                    TimeU.hm(seg.schedIn),
                    inStr,
                    TimeU.hm(seg.schedOut),
                    outStr,
                    seg.statusLabel,
                    seg.lateMin.toString(),
                    seg.earlyMin.toString(),
                    hours,
                    seg.overtimeMin.toString(),
                    seg.reason ?: "",
                    seg.note ?: ""
                )
                sb.append(fields.joinToString(",") { csv(it) }).append("\r\n")
            }
        }
    }

    private fun buildExplainCsv(baseMonth: YearMonth, all: Boolean): String {
        val today = LocalDate.now()
        val grouped = java.util.TreeMap<YearMonth, MutableList<com.work.kaoqin.core.DayResult>>()
        for (dateStr in app.repo.getAbsenceDates()) {
            val r = try {
                AttendanceCalc.dayResult(dateStr, app.repo, app.prefs)
            } catch (_: Exception) {
                continue
            }
            if (r.isFuture || !r.localDate.isBefore(today)) continue
            if (!r.workday.isWorkday || r.explainedHalf <= 0) continue
            val ym = YearMonth.from(r.localDate)
            if (!all && ym != baseMonth) continue
            grouped.getOrPut(ym) { ArrayList() }.add(r)
        }

        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append("日期,半天,全天,星期,原因,备注\r\n")
        if (grouped.isEmpty()) return sb.toString()

        var lastYear: Int? = null
        for ((month, list) in grouped) {
            if (lastYear != month.year) {
                sb.append(csv("${month.year}年")).append(",,,,,\r\n")
                lastYear = month.year
            }
            sb.append(csv("${month.monthValue}月")).append(",,,,,\r\n")
            for (d in list.sortedBy { it.date }) {
                val full = d.explainedHalf >= 2
                val dayNo = d.localDate.dayOfMonth.toString()
                val segs = d.segments.filter { it.status == Status.EXPLAINED }
                val reason = segs.map { it.reason?.trim().orEmpty() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString("；")
                    .ifBlank { "已说明" }
                val note = segs.map { it.note?.trim().orEmpty() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString("；")
                val fields = listOf(
                    "日期",
                    if (full) "" else dayNo,
                    if (full) dayNo else "",
                    TimeU.weekCn(d.localDate),
                    reason,
                    note
                )
                sb.append(fields.joinToString(",") { csv(it) }).append("\r\n")
            }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    private fun exportCsvToUri(uri: Uri) {
        val act = requireActivity()
        val resolver = act.applicationContext.contentResolver
        val fallbackName = pendingCsvFallbackName.ifBlank { "考勤记录_${YearMonth.now()}.csv" }
        val range = pendingCsvRange
        val kind = pendingCsvKind
        tvExportPath.text = "正在导出…"
        Thread {
            var result: CsvExportResult? = null
            var error: String? = null
            try {
                val ym = YearMonth.now()
                val csvText = if (kind == "explain") {
                    buildExplainCsv(ym, range == "all")
                } else {
                    buildAttendanceCsv(range == "all")
                }
                val bytes = csvText.toByteArray(Charsets.UTF_8)
                if (!writeBytes(resolver, uri, bytes)) throw IllegalStateException("写入 CSV 文件失败")
                val savedName = queryDocumentName(resolver, uri) ?: fallbackName
                result = CsvExportResult(uri, savedName)
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }

            act.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                val res = result
                if (res == null) {
                    val msg = error ?: "未知错误"
                    tvExportPath.text = "导出失败：$msg"
                    Toast.makeText(requireContext(), "导出失败：$msg", Toast.LENGTH_LONG).show()
                } else {
                    tvExportPath.text = "已导出：${res.fileName}"
                    showCsvExportSuccessDialog(res)
                }
            }
        }.start()
    }

    private fun queryDocumentName(resolver: ContentResolver, docUri: Uri): String? {
        return try {
            resolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeBytes(resolver: ContentResolver, uri: Uri, bytes: ByteArray): Boolean {
        for (mode in listOf("wt", "w")) {
            try {
                val out = resolver.openOutputStream(uri, mode) ?: continue
                out.use {
                    it.write(bytes)
                    it.flush()
                }
                return true
            } catch (_: Exception) {
                // 换一种写入模式再试
            }
        }
        return false
    }

    private fun showCsvExportSuccessDialog(res: CsvExportResult) {
        if (!isAdded) return
        AlertDialog.Builder(requireContext())
            .setTitle("导出成功")
            .setMessage("已保存到所选位置：${res.fileName}\n\n可在系统“文件管理”里查看或清理。")
            .setNegativeButton("完成", null)
            .setPositiveButton("分享") { _, _ -> shareCsv(res.uri) }
            .show()
    }

    private fun shareCsv(uri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(requireContext().contentResolver, "导出数据", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享导出数据"))
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "无法分享：${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}