package com.work.kaoqin.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.DayResult
import com.work.kaoqin.core.Season
import com.work.kaoqin.core.SeasonSwitcher
import com.work.kaoqin.core.SegmentResult
import com.work.kaoqin.core.ShiftType
import com.work.kaoqin.core.Status
import com.work.kaoqin.core.TimeU
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs

class HomeFragment : Fragment(R.layout.fragment_home) {

    private lateinit var tvDate: TextView
    private lateinit var tvDateSub: TextView
    private lateinit var btnSeason: MaterialButton
    private lateinit var tvShiftName: TextView
    private lateinit var btnChangeShift: MaterialButton
    private lateinit var tvShiftTimes: TextView
    private lateinit var tvWorkInfo: TextView
    private lateinit var tvProgress: TextView
    private lateinit var tvNextSlot: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var btnPunch: MaterialButton
    private lateinit var tvLive: TextView
    private lateinit var tvAllDoneNote: TextView
    private lateinit var tvAllRecords: TextView
    private lateinit var llTimeline: LinearLayout
    private lateinit var tvCameraNote: TextView

    private var targetDate: String = ""
    private var targetSlot: Int = 0

    private data class SlotWindow(val slot: Int, val at: Long, val start: Long, val end: Long, val filled: Boolean)
    private data class PendingCapture(val punchId: Long, val date: String, val slot: Int)

    private var pendingPermissionCapture: PendingCapture? = null
    private val captureQueue = ArrayDeque<PendingCapture>()
    private var captureRunning = false
    private var cameraExecutor: ExecutorService? = null

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 30_000L)
        }
    }

    private val cameraPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val p = pendingPermissionCapture
        pendingPermissionCapture = null
        if (granted && p != null) {
            enqueueCapture(p)
        } else if (!granted) {
            toast("未授权相机，本次已打卡但未拍照")
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvDate = view.findViewById(R.id.tvDate)
        tvDateSub = view.findViewById(R.id.tvDateSub)
        btnSeason = view.findViewById(R.id.btnSeason)
        tvShiftName = view.findViewById(R.id.tvShiftName)
        btnChangeShift = view.findViewById(R.id.btnChangeShift)
        tvShiftTimes = view.findViewById(R.id.tvShiftTimes)
        tvWorkInfo = view.findViewById(R.id.tvWorkInfo)
        tvProgress = view.findViewById(R.id.tvProgress)
        tvNextSlot = view.findViewById(R.id.tvNextSlot)
        tvCountdown = view.findViewById(R.id.tvCountdown)
        btnPunch = view.findViewById(R.id.btnPunch)
        tvLive = view.findViewById(R.id.tvLive)
        tvAllDoneNote = view.findViewById(R.id.tvAllDoneNote)
        tvAllRecords = view.findViewById(R.id.tvAllRecords)
        llTimeline = view.findViewById(R.id.llTimeline)
        tvCameraNote = view.findViewById(R.id.tvCameraNote)

        btnSeason.setOnClickListener { showSeasonDialog() }
        btnChangeShift.setOnClickListener { showShiftDialog() }
        btnPunch.setOnClickListener { onPunchClick() }
        tvAllRecords.setOnClickListener { if (targetDate.isNotEmpty()) openDayDetail(targetDate) }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 30_000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        handler.removeCallbacks(ticker)
        captureQueue.clear()
        pendingPermissionCapture = null
        try { cameraExecutor?.shutdown() } catch (_: Exception) {}
        cameraExecutor = null
    }

    private fun app(): App = requireActivity().application as App

    private fun toast(msg: String) {
        if (isAdded) Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }

    private fun refresh() {
        if (!isAdded) return
        val a = app()
        val now = System.currentTimeMillis()
        val date = AttendanceCalc.currentAttendanceDate(a.prefs, a.repo, now)
        val ds = date.toString()
        targetDate = ds
        AttendanceCalc.ensureMeta(ds, a.repo, a.prefs)
        val r = AttendanceCalc.dayResult(ds, a.repo, a.prefs, now)

        tvDate.text = "${date.monthValue}月${date.dayOfMonth}日 ${TimeU.weekCn(date)}"
        tvDateSub.text = if (date == LocalDate.now()) "今天" else "${r.shiftName} · 夜班归属日"
        btnSeason.text = "${r.season.label} ⇄"

        tvShiftName.text = r.shiftName
        tvShiftTimes.text = TimeU.timesSummary(r.shift, r.times)
        val wd = r.workday
        val base = if (wd.isWorkday) "工作日" else "休息日"
        val extra = when {
            wd.source == "手动调整" -> " · 手动调整"
            wd.detail != base -> " · ${wd.detail}"
            else -> ""
        }
        tvWorkInfo.text = "$base$extra"
        tvWorkInfo.setTextColor(
            ContextCompat.getColor(requireContext(), if (wd.isWorkday) R.color.text_secondary else R.color.warn)
        )

        // 打卡时间窗：默认应打时间前后各 60 分钟（可在设置里调整）
        val beforeMs = a.prefs.punchBefore * 60_000L
        val afterMs = a.prefs.punchAfter * 60_000L
        val slotCount = r.times.size.coerceAtLeast(2)
        val filled = r.punches.map { it.slot }.toSet()
        val filledCount = (0 until slotCount).count { it in filled }
        val allFilled = filledCount >= slotCount

        val windows = (0 until slotCount).map { i ->
            val at = TimeU.slotMillis(date, r.times, i)
            SlotWindow(i, at, at - beforeMs, at + afterMs, i in filled)
        }
        val open = windows.filter { now in it.start..it.end }
        // 有开放窗口时：优先还没打的时段；都打过了，就允许对窗口内的时段重复打卡
        val chosen: SlotWindow? = if (open.isNotEmpty()) {
            open.filter { !it.filled }.minByOrNull { abs(it.at - now) } ?: open.minByOrNull { abs(it.at - now) }
        } else null

        tvProgress.text = "今日进度 $filledCount / $slotCount"
        if (chosen != null) {
            targetSlot = chosen.slot
            btnPunch.isEnabled = true
            val slotName = r.slotNames.getOrElse(chosen.slot) { "打卡" }
            tvNextSlot.text = if (chosen.filled) "重复打卡 · $slotName" else "下一张 · $slotName"
            val diff = chosen.at - now
            val label = TimeU.slotTimeLabel(r.times, chosen.slot)
            tvCountdown.text = when {
                abs(diff) < 60_000L -> "应 $label · 就是现在"
                diff > 0 -> "应 $label · 还有 ${TimeU.offsetCn(diff)}"
                else -> "应 $label · 已过 ${TimeU.offsetCn(diff)}"
            }
            setPunchButtonText(slotName)
            if (chosen.filled) {
                tvAllDoneNote.visibility = View.VISIBLE
                tvAllDoneNote.text = "该时段已打过卡，再打一次会作为重复记录保留；统计按最早上班、最晚下班计算"
            } else {
                tvAllDoneNote.visibility = View.GONE
            }
        } else {
            targetSlot = -1
            btnPunch.isEnabled = false
            btnPunch.text = "暂不可打卡"
            val upcoming = windows.filter { !it.filled && it.start > now }.minByOrNull { it.start }
            if (upcoming != null) {
                val label = TimeU.slotTimeLabel(r.times, upcoming.slot)
                tvNextSlot.text = "下一张 · ${r.slotNames.getOrElse(upcoming.slot) { "打卡" }}"
                tvCountdown.text = "${TimeU.hmOfDay(upcoming.start)} 起可打卡 · 还有 ${TimeU.offsetCn(upcoming.start - now)}"
                tvAllDoneNote.visibility = View.VISIBLE
                tvAllDoneNote.text = "开放时间：${TimeU.hmOfDay(upcoming.start)} – ${TimeU.hmOfDay(upcoming.end)}（应打 $label）"
            } else if (allFilled) {
                tvNextSlot.text = "今日打卡已完成"
                tvCountdown.text = "今日打卡时间段已结束"
                tvAllDoneNote.visibility = View.GONE
            } else {
                tvNextSlot.text = "今日打卡时间已结束"
                tvCountdown.text = "还有漏打的卡，可到“统计”里点今天补卡"
                tvAllDoneNote.visibility = View.GONE
            }
        }

        val liveSeg = r.segments.firstOrNull { it.status == Status.ONGOING && it.liveMin > 0 }
        if (liveSeg != null) {
            tvLive.visibility = View.VISIBLE
            tvLive.text = "${liveSeg.name}已工作 ${TimeU.durationCn(liveSeg.liveMin)}"
        } else if (r.totalWorkMin > 0) {
            tvLive.visibility = View.VISIBLE
            tvLive.text = "今日已工作 ${TimeU.durationCn(r.totalWorkMin)}"
        } else {
            tvLive.visibility = View.GONE
        }

        tvCameraNote.text = if (a.prefs.cameraEnabled) {
            "点击打卡直接记录时间，同时后台静默拍照（约 160×120，不弹拍照界面），照片仅保存在本机"
        } else {
            "打卡拍照已关闭，可在“设置”中开启"
        }

        // 今日时段打卡总览：每个时段一块，仅显示最早上班卡 / 最晚下班卡；全部记录点开当日详情查看
        renderHomeRecords(r, windows, now)
    }

    // ---------------- 首页打卡按钮文字 & 今日时段总览 ----------------

    private fun openDayDetail(date: String) {
        startActivity(Intent(requireContext(), DayDetailActivity::class.java).putExtra("date", date))
    }

    /**
     * 把打卡点名称拆成“时段 / 动作”两行：
     * 上午上班 → 上午 / 上班打卡；下午下班 → 下午 / 下班打卡；上班 → 单行“上班打卡”。
     */
    private fun splitPunchLabel(raw: String): Pair<String?, String> {
        val name = raw.trim().ifBlank { "打卡" }
        val actionIdx = listOf("上班", "下班").map { name.indexOf(it) }.filter { it >= 0 }.minOrNull()
        if (actionIdx != null) {
            val prefix = name.substring(0, actionIdx).trim()
            var action = name.substring(actionIdx).trim()
            if (action.endsWith("打卡")) action = action.removeSuffix("打卡").trim()
            val bottom = if (action.isBlank()) "打卡" else action + "打卡"
            return prefix.ifEmpty { null } to bottom
        }
        val prefixes = listOf("上午", "下午", "早上", "晚上", "夜间", "夜班", "白天", "凌晨")
        val p = prefixes.firstOrNull { name.startsWith(it) && name.length > it.length }
        if (p != null) {
            val rest = name.removePrefix(p).trim().ifBlank { "打卡" }
            val bottom = when {
                rest == "打卡" -> "打卡"
                rest.endsWith("打卡") -> rest
                else -> rest + "打卡"
            }
            return p to bottom
        }
        val bottom = if (name == "打卡" || name.endsWith("打卡")) name else name + "打卡"
        return null to bottom
    }

    private fun setPunchButtonText(slotName: String) {
        val (top, bottom) = splitPunchLabel(slotName)
        if (top == null) {
            btnPunch.text = bottom
            return
        }
        val sp = SpannableStringBuilder()
        val first = SpannableString(top + "\n")
        first.setSpan(RelativeSizeSpan(0.78f), 0, top.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.append(first)
        sp.append(bottom)
        btnPunch.text = sp
    }

    private fun setStatePill(tv: TextView, text: String, statusKey: String) {
        val st = statusStyle(statusKey)
        tv.text = text
        tv.setTextColor(st.fg)
        tv.background = if (st.outline) roundedBg(st.bg, 8f, st.fg, 1.2f) else roundedBg(st.bg, 8f)
    }

    private fun segmentHeader(seg: SegmentResult, anyOpen: Boolean, twoSeg: Boolean): Pair<String, String> {
        return when (seg.status) {
            Status.NORMAL -> "已完成" to Status.NORMAL
            Status.LATE -> "迟到" to Status.LATE
            Status.EARLY -> "早退" to Status.EARLY
            Status.LATE_EARLY -> "迟到早退" to Status.LATE_EARLY
            Status.MISSING -> "缺卡" to Status.MISSING
            Status.ABSENT -> (if (twoSeg) "缺勤半天" else "缺勤 1 天") to Status.ABSENT
            Status.EXPLAINED -> "已说明" to Status.EXPLAINED
            Status.REST -> "休息" to Status.REST
            Status.REST_WORK -> "加班" to Status.REST_WORK
            Status.ONGOING -> "进行中" to Status.ONGOING
            Status.PENDING -> if (anyOpen) "可打卡" to Status.ONGOING else "待打卡" to Status.PENDING
            else -> seg.statusLabel to seg.status
        }
    }

    private fun renderHomeRecords(r: DayResult, windows: List<SlotWindow>, now: Long) {
        llTimeline.removeAllViews()
        val inflater = layoutInflater
        val ctx = requireContext()
        val restDay = !r.workday.isWorkday
        val twoSeg = r.segments.size >= 2

        r.segments.forEachIndexed { segIdx, seg ->
            val block = inflater.inflate(R.layout.item_home_segment, llTimeline, false)
            val blp = block.layoutParams as LinearLayout.LayoutParams
            blp.bottomMargin = dp(if (segIdx == r.segments.lastIndex) 2 else 10)
            block.layoutParams = blp
            block.background = roundedBg(0xFFF8FAFC.toInt(), 12f, 0xFFE2E8F0.toInt(), 1f)
            block.setOnClickListener { openDayDetail(r.date) }

            val tvSegName = block.findViewById<TextView>(R.id.tvSegName)
            val tvSegTime = block.findViewById<TextView>(R.id.tvSegTime)
            val tvSegState = block.findViewById<TextView>(R.id.tvSegState)
            val llRows = block.findViewById<LinearLayout>(R.id.llRows)
            tvSegName.text = seg.name
            tvSegTime.text = TimeU.segScheduleCn(r.times, seg.segment)

            val segWindows = windows.filter { it.slot == seg.inSlot || it.slot == seg.outSlot }
            val anyOpen = segWindows.any { now in it.start..it.end }
            val (headText, headStatus) = segmentHeader(seg, anyOpen, twoSeg)
            setStatePill(tvSegState, headText, headStatus)

            val slots = listOf(seg.inSlot, seg.outSlot)
            slots.forEachIndexed { rowIdx, slot ->
                if (rowIdx > 0) {
                    val divider = View(ctx)
                    divider.setBackgroundColor(0xFFE9EEF5.toInt())
                    val dlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                    dlp.marginStart = dp(56)
                    llRows.addView(divider, dlp)
                }

                val row = inflater.inflate(R.layout.item_slot_row, llRows, false)
                val ivThumb = row.findViewById<ImageView>(R.id.ivThumb)
                val tvSlot = row.findViewById<TextView>(R.id.tvSlot)
                val tvSched = row.findViewById<TextView>(R.id.tvSched)
                val tvActual = row.findViewById<TextView>(R.id.tvActual)
                val tvState = row.findViewById<TextView>(R.id.tvState)
                val tvMore = row.findViewById<TextView>(R.id.tvMore)

                val isIn = slot == seg.inSlot
                val slotPunches = r.punches.filter { it.slot == slot }
                val shown = if (isIn) slotPunches.minByOrNull { it.time } else slotPunches.maxByOrNull { it.time }
                val slotWindow = windows.firstOrNull { it.slot == slot }

                tvSlot.text = r.slotNames.getOrElse(slot) { "打卡" }
                tvSched.text = "应 " + TimeU.slotTimeLabel(r.times, slot)

                if (shown != null) {
                    bindPunchThumb(ivThumb, shown.photo) { path -> showPhotoDialog(path) }
                    var actual = "实打 ${TimeU.hmOfDay(shown.time)}"
                    if (shown.source == "MANUAL") actual += " · 补录"
                    tvActual.text = actual
                    tvActual.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))

                    val state: Pair<String, String> = when {
                        restDay -> "加班" to Status.REST_WORK
                        isIn && seg.lateMin > 0 -> "迟到 ${seg.lateMin} 分" to Status.LATE
                        !isIn && seg.earlyMin > 0 -> "早退 ${seg.earlyMin} 分" to Status.EARLY
                        else -> "已打卡" to Status.NORMAL
                    }
                    setStatePill(tvState, state.first, state.second)
                    if (slotPunches.size > 1) {
                        tvMore.visibility = View.VISIBLE
                        tvMore.text = "共 ${slotPunches.size} 条"
                    } else {
                        tvMore.visibility = View.GONE
                    }
                } else {
                    bindEmptySlotThumb(ivThumb)
                    val inWindow = slotWindow != null && now in slotWindow.start..slotWindow.end
                    val beforeWindow = slotWindow != null && now < slotWindow.start
                    when {
                        seg.status == Status.EXPLAINED -> {
                            tvActual.text = "已说明" + (seg.reason?.let { " · $it" } ?: "")
                            tvActual.setTextColor(statusStyle(Status.EXPLAINED).fg)
                            setStatePill(tvState, "已说明", Status.EXPLAINED)
                        }
                        restDay && seg.status == Status.REST -> {
                            tvActual.text = "休息日"
                            tvActual.setTextColor(statusStyle(Status.REST).fg)
                            setStatePill(tvState, "休息", Status.REST)
                        }
                        seg.status == Status.ABSENT -> {
                            tvActual.text = "未打卡"
                            tvActual.setTextColor(statusStyle(Status.ABSENT).fg)
                            setStatePill(tvState, "缺勤", Status.ABSENT)
                        }
                        seg.status == Status.MISSING -> {
                            tvActual.text = if (isIn) "缺上班卡" else "缺下班卡"
                            tvActual.setTextColor(statusStyle(Status.MISSING).fg)
                            setStatePill(tvState, "缺卡", Status.MISSING)
                        }
                        inWindow -> {
                            tvActual.text = "现在可打卡"
                            tvActual.setTextColor(statusStyle(Status.ONGOING).fg)
                            setStatePill(tvState, "可打卡", Status.ONGOING)
                        }
                        beforeWindow -> {
                            tvActual.text = "尚未到打卡时间"
                            tvActual.setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
                            setStatePill(tvState, "待打卡", Status.PENDING)
                        }
                        else -> {
                            tvActual.text = "未打卡"
                            tvActual.setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
                            setStatePill(tvState, "未打卡", Status.PENDING)
                        }
                    }
                    tvMore.visibility = View.GONE
                }

                row.setOnClickListener { openDayDetail(r.date) }
                llRows.addView(row)
            }
            llTimeline.addView(block)
        }
    }

    private fun onPunchClick() {
        if (targetDate.isEmpty() || targetSlot < 0) return
        val a = app()
        val meta = AttendanceCalc.ensureMeta(targetDate, a.repo, a.prefs)
        // 点击时再校验一次打卡时间窗，防止跨过窗口边界
        val now = System.currentTimeMillis()
        val date = LocalDate.parse(targetDate)
        val at = TimeU.slotMillis(date, meta.times, targetSlot)
        val beforeMs = a.prefs.punchBefore * 60_000L
        val afterMs = a.prefs.punchAfter * 60_000L
        if (now < at - beforeMs || now > at + afterMs) {
            toast("不在打卡时间段内")
            refresh()
            return
        }

        val slot = targetSlot
        val dateStr = targetDate
        val punchTime = System.currentTimeMillis()
        // 直接记录打卡，不弹拍照界面
        val id = a.repo.addPunch(dateStr, slot, punchTime, null, "NORMAL")
        vibrate()
        toast("已打卡：${a.prefs.slotNameOf(meta.shift, slot)} ${TimeU.hmOfDay(punchTime)}")
        refresh()

        // 后台静默调用前置摄像头拍一张小照片，拍完写入这条打卡记录
        if (a.prefs.cameraEnabled && hasFrontCamera() && id > 0) {
            val task = PendingCapture(id, dateStr, slot)
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                enqueueCapture(task)
            } else {
                pendingPermissionCapture = task
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    private fun hasFrontCamera(): Boolean {
        val pm = requireContext().packageManager
        return pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
    }

    // ---------------- 后台静默拍照 ----------------

    private fun enqueueCapture(task: PendingCapture) {
        captureQueue.addLast(task)
        if (!captureRunning) startNextCapture()
    }

    private fun startNextCapture() {
        if (!isAdded || view == null) {
            captureQueue.clear()
            captureRunning = false
            return
        }
        val task = captureQueue.removeFirstOrNull()
        if (task == null) {
            captureRunning = false
            return
        }
        captureRunning = true
        val appCtx = requireContext().applicationContext
        val act = activity
        val future = ProcessCameraProvider.getInstance(appCtx)
        future.addListener({
            val provider: ProcessCameraProvider = try {
                future.get()
            } catch (e: Exception) {
                finishCapture(null, task, act)
                return@addListener
            }
            if (!isAdded || view == null) {
                finishCapture(null, task, act)
                return@addListener
            }
            try {
                if (!provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    finishCapture(null, task, act)
                    return@addListener
                }
                val rotation = if (Build.VERSION.SDK_INT >= 30) {
                    @Suppress("DEPRECATION")
                    (act?.display?.rotation ?: 0)
                } else {
                    @Suppress("DEPRECATION")
                    (act?.windowManager?.defaultDisplay?.rotation ?: 0)
                }
                val ic = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(30)
                    .setTargetRotation(rotation)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(viewLifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, ic)

                val raw = File(appCtx.cacheDir, "bg_capture_${task.punchId}_${System.currentTimeMillis()}.jpg")
                val opts = ImageCapture.OutputFileOptions.Builder(raw).build()
                val ex = cameraExecutor ?: Executors.newSingleThreadExecutor().also { cameraExecutor = it }
                ic.takePicture(opts, ex, object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        val saved = processBgPhoto(appCtx, raw, task)
                        try { raw.delete() } catch (_: Exception) {}
                        ContextCompat.getMainExecutor(appCtx).execute {
                            try { provider.unbindAll() } catch (_: Exception) {}
                            finishCapture(saved, task, act)
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        try { raw.delete() } catch (_: Exception) {}
                        ContextCompat.getMainExecutor(appCtx).execute {
                            try { provider.unbindAll() } catch (_: Exception) {}
                            finishCapture(null, task, act)
                        }
                    }
                })
            } catch (e: Exception) {
                try { provider.unbindAll() } catch (_: Exception) {}
                finishCapture(null, task, act)
            }
        }, ContextCompat.getMainExecutor(appCtx))
    }

    private fun finishCapture(savedPath: String?, task: PendingCapture, act: Activity?) {
        if (savedPath != null) {
            try {
                (act?.application as? App)?.repo?.updatePunchPhoto(task.punchId, savedPath)
            } catch (_: Exception) {
            }
        } else if (act != null && !act.isFinishing) {
            Toast.makeText(act, "后台拍照失败，本次打卡已记录", Toast.LENGTH_SHORT).show()
        }
        if (act == null) {
            captureRunning = false
            captureQueue.clear()
            return
        }
        act.runOnUiThread {
            if (!isAdded || view == null) {
                captureRunning = false
                captureQueue.clear()
                return@runOnUiThread
            }
            refresh()
            captureRunning = false
            if (captureQueue.isNotEmpty()) startNextCapture()
        }
    }

    /** 把原始照片压缩成约 160px 长边、低质量 JPEG，单张约几 KB。 */
    private fun processBgPhoto(ctx: Context, raw: File, task: PendingCapture): String? {
        if (!raw.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(raw.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val target = 160
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target || bounds.outHeight / (sample * 2) >= target) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeFile(raw.absolutePath, opts) ?: return null

            val orientation = try {
                ExifInterface(raw.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(-1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            }
            if (!matrix.isIdentity) {
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            }
            val longSide = maxOf(bmp.width, bmp.height)
            if (longSide > target) {
                val scale = target.toFloat() / longSide
                bmp = Bitmap.createScaledBitmap(
                    bmp,
                    maxOf(1, (bmp.width * scale).toInt()),
                    maxOf(1, (bmp.height * scale).toInt()),
                    true
                )
            }
            val dir = File(ctx.filesDir, "photos/" + task.date.substring(0, 7))
            if (!dir.exists()) dir.mkdirs()
            val out = File(dir, "p_${task.date}_${task.slot}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(out).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 35, fos) }
            out.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun vibrate() {
        try {
            val ctx = requireContext()
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(60)
            }
        } catch (_: Exception) {
        }
    }

    private fun showPhotoDialog(path: String) {
        if (!showFullscreenPhoto(requireContext(), path)) toast("照片文件不存在")
    }

    private fun showSeasonDialog() {
        val cur = app().prefs.season
        val labels = arrayOf("夏季班", "冬季班")
        AlertDialog.Builder(requireContext())
            .setTitle("切换季节班次")
            .setSingleChoiceItems(labels, cur.ordinal) { dialog, which ->
                dialog.dismiss()
                val msg = SeasonSwitcher.apply(Season.all[which], app().repo, app().prefs)
                toast(msg)
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showShiftDialog() {
        val a = app()
        val date = targetDate
        if (date.isEmpty()) return
        val meta = AttendanceCalc.ensureMeta(date, a.repo, a.prefs)
        val shifts = a.prefs.selectableShifts().toMutableList()
        if (meta.shift !in shifts) shifts.add(meta.shift)
        val labels = shifts.map { shiftChoiceLabel(a.prefs, it) }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("切换班次")
            .setSingleChoiceItems(labels, shifts.indexOf(meta.shift)) { dialog, which ->
                dialog.dismiss()
                val ns = shifts[which]
                if (ns == meta.shift) return@setSingleChoiceItems
                if (a.repo.getPunches(date).isNotEmpty()) {
                    AlertDialog.Builder(requireContext())
                        .setTitle("切换班次")
                        .setMessage("当天已有打卡记录，切换后将按新班次的时段顺序重新对应，确定切换吗？")
                        .setPositiveButton("切换") { _, _ -> applyShift(date, ns) }
                        .setNegativeButton("取消", null)
                        .show()
                } else {
                    applyShift(date, ns)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun applyShift(date: String, ns: ShiftType) {
        val a = app()
        val meta = AttendanceCalc.ensureMeta(date, a.repo, a.prefs)
        a.repo.saveDayMeta(meta.copy(shift = ns, times = a.prefs.getTimes(meta.season, ns)))
        toast("已切换为${a.prefs.shiftNameOf(ns)}")
        refresh()
    }

    private fun shiftChoiceLabel(prefs: com.work.kaoqin.data.Prefs, shift: ShiftType): String {
        return when (shift) {
            ShiftType.ADMIN -> "行政班（4 次打卡）"
            ShiftType.DAY -> "长白班（2 次打卡）"
            ShiftType.NIGHT -> "长夜班（2 次打卡，跨天）"
            ShiftType.CUSTOM -> {
                val count = prefs.slotCountOf(shift)
                val cross = AttendanceCalc.isCrossDayShift(prefs.getTimes(prefs.season, shift))
                "${prefs.shiftNameOf(shift)}（$count 次打卡${if (cross) "，跨天" else ""}）"
            }
        }
    }
}