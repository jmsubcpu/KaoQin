package com.work.kaoqin.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.widget.doOnTextChanged
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.AttendanceCalc
import com.work.kaoqin.core.DayResult
import com.work.kaoqin.core.SegmentResult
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
    private lateinit var svDetail: ScrollView
    private lateinit var llList: LinearLayout
    private lateinit var llExplainSearch: LinearLayout
    private lateinit var etExplainSearch: EditText
    private lateinit var btnClearSearch: TextView
    private lateinit var svSearchResults: ScrollView
    private lateinit var llSearchResults: LinearLayout
    private var ym: YearMonth = YearMonth.now()
    private var type: String = "attend"

    private data class CardTag(val text: String, val fg: Int, val bg: Int)
    private data class CardEntry(val tags: List<CardTag>, val note: String? = null)
    private data class InfoCard(
        val date: LocalDate,
        val badge: CardTag,
        val entries: List<CardEntry>,
        val selectable: Boolean = false
    )

    private data class SelectableRow(val dateKey: String, val item: View, val check: TextView)
    private data class ExplainSearchHit(
        val date: LocalDate,
        val full: Boolean,
        val day: DayResult,
        val note: String
    )

    private var selectionMode = false
    private val selectedDates = LinkedHashSet<String>()
    private val selectableRows = ArrayList<SelectableRow>()
    private var explainMonths: List<ExplainMonth> = emptyList()
    private val explainRowViews = HashMap<String, View>()
    private val explainMonthBanners = HashMap<YearMonth, View>()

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
        svDetail = findViewById(R.id.svDetail)
        llList = findViewById(R.id.llDetailList)
        llExplainSearch = findViewById(R.id.llExplainSearch)
        etExplainSearch = findViewById(R.id.etExplainSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        svSearchResults = findViewById(R.id.svSearchResults)
        llSearchResults = findViewById(R.id.llSearchResults)
        findViewById<View>(R.id.btnBack).setOnClickListener {
            if (selectionMode) {
                exitSelectionMode()
            } else if (type == "explain" && etExplainSearch.text.isNotEmpty()) {
                etExplainSearch.setText("")
                etExplainSearch.clearFocus()
                hideSearchKeyboard()
            } else {
                finish()
            }
        }
        tvSelectAll.setOnClickListener { toggleSelectAll() }
        btnDeleteSelected.setOnClickListener { confirmDeleteSelected() }
        btnClearSearch.setOnClickListener {
            etExplainSearch.setText("")
            etExplainSearch.clearFocus()
            hideSearchKeyboard()
        }
        etExplainSearch.doOnTextChanged { text, _, _, _ ->
            updateExplainSearch(text?.toString().orEmpty())
        }
        etExplainSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideSearchKeyboard()
                etExplainSearch.clearFocus()
                true
            } else false
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selectionMode) {
                    exitSelectionMode()
                } else if (type == "explain" && etExplainSearch.text.isNotEmpty()) {
                    etExplainSearch.setText("")
                    etExplainSearch.clearFocus()
                    hideSearchKeyboard()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        render()
    }

    private fun formatDays(half: Int): String = if (half % 2 == 0) "${half / 2}" else "${half / 2}.5"

    private fun openDayDetail(date: LocalDate) {
        startActivity(
            Intent(this, DayDetailActivity::class.java).putExtra("date", date.toString())
        )
    }

    // ---------------- 标签样式 ----------------

    private fun tag(text: String, fg: Int, bg: Int) = CardTag(text, fg, bg)

    private fun successTag(text: String) = tag(text, 0xFF15803D.toInt(), 0xFFE4F5EA.toInt())
    private fun dangerTag(text: String) = tag(text, 0xFFDC2626.toInt(), 0xFFFDE8E8.toInt())
    private fun warnTag(text: String) = tag(text, 0xFFB45309.toInt(), 0xFFFDEED4.toInt())
    private fun primaryTag(text: String) = tag(text, 0xFF2563EB.toInt(), 0xFFE8F0FE.toInt())
    private fun extraTag(text: String) = tag(text, 0xFF6D28D9.toInt(), 0xFFEFE8FD.toInt())
    private fun neutralTag(text: String) = tag(text, 0xFF64748B.toInt(), 0xFFEEF2F7.toInt())
    private fun slateTag(text: String) = tag(text, 0xFF475569.toInt(), 0xFFE6EAF1.toInt())

    private fun scopeBadge(isFullScope: Boolean): CardTag {
        val st = scopeStyle(isFullScope)
        return tag(if (isFullScope) "全天" else "半天", st.fg, st.bg)
    }

    private fun missingDetail(d: DayResult): String? =
        d.segments
            .filter { it.status == Status.ABSENT || it.status == Status.MISSING }
            .joinToString("；") { seg ->
                val what = if (seg.status == Status.ABSENT) "未打卡" else seg.statusLabel.substringBefore(" ·")
                "${seg.name}$what"
            }
            .ifBlank { null }

    private fun explainEntries(d: DayResult, isFullScope: Boolean): List<CardEntry> {
        val segs = d.segments.filter { it.status == Status.EXPLAINED }
        val entries: List<SegmentResult> = when {
            segs.isEmpty() -> emptyList()
            // 全天两个时段填写的是同一条说明，合并成一条展示，不再重复标时段
            segs.size > 1 && segs.all { it.reason == segs.first().reason && it.note == segs.first().note } -> listOf(segs.first())
            else -> segs
        }
        if (entries.isEmpty()) {
            return listOf(CardEntry(listOf(slateTag("已说明"))))
        }
        return entries.map { seg ->
            val chips = ArrayList<CardTag>()
            // 半天说明（或全天但上下午说明不同）时标出具体时段
            if ((!isFullScope || entries.size > 1) && seg.name.isNotBlank()) {
                chips.add(neutralTag(seg.name))
            }
            val reason = seg.reason?.trim().orEmpty().ifEmpty { "已说明" }
            val style = reasonStyle(reason)
            chips.add(tag(reason, style.fg, style.bg))
            CardEntry(chips, seg.note?.trim().orEmpty().ifEmpty { null })
        }
    }

    // ---------------- 情况说明：全部月份表格化展示 ----------------

    private data class ExplainMonth(
        val ym: YearMonth,
        val full: List<DayResult>,
        val half: List<DayResult>
    )

    private fun renderAllExplain() {
        val today = LocalDate.now()
        val grouped = java.util.TreeMap<YearMonth, MutableList<DayResult>>()
        for (dateStr in app.repo.getAbsenceDates()) {
            val r = try {
                AttendanceCalc.dayResult(dateStr, app.repo, app.prefs)
            } catch (_: Exception) {
                continue
            }
            if (r.isFuture || !r.localDate.isBefore(today)) continue
            if (!r.workday.isWorkday || r.explainedHalf <= 0) continue
            grouped.getOrPut(YearMonth.from(r.localDate)) { ArrayList() }.add(r)
        }
        val currentYm = YearMonth.now()
        if (!grouped.containsKey(currentYm)) grouped[currentYm] = ArrayList()

        val months = grouped.map { (m, list) ->
            ExplainMonth(
                ym = m,
                full = list.filter { it.explainedHalf >= 2 }.sortedBy { it.date },
                half = list.filter { it.explainedHalf == 1 }.sortedBy { it.date }
            )
        }
        val curMonth = months.firstOrNull { it.ym == currentYm }
        val curFull = curMonth?.full?.size ?: 0
        val curHalf = curMonth?.half?.size ?: 0
        tvSubtitle.text = "全部记录 · 本月：全天说明 $curFull 天 · 半天说明 $curHalf 个半天"
        explainMonths = months
        explainRowViews.clear()
        explainMonthBanners.clear()

        var lastYear: Int? = null
        var currentBanner: View? = null
        for (m in months) {
            if (lastYear != m.ym.year) {
                addYearBanner(m.ym.year)
                lastYear = m.ym.year
            }
            val banner = addMonthBanner(m.ym, m.full.size, m.half.size)
            explainMonthBanners[m.ym] = banner
            if (m.ym == currentYm) currentBanner = banner
            addExplainBox(true, m.full)
            addExplainBox(false, m.half)
        }
        currentBanner?.let { target ->
            svDetail.post {
                if (target.parent == null) return@post
                svDetail.scrollTo(0, (target.top - dp(4)).coerceAtLeast(0))
            }
        }
    }

    private fun addYearBanner(year: Int) {
        val tv = TextView(this)
        tv.text = "${year}年"
        tv.textSize = 14.5f
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.setTextColor(Color.WHITE)
        tv.background = roundedBg(0xFF334155.toInt(), 10f)
        tv.setPadding(dp(14), dp(9), dp(14), dp(9))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = if (llList.childCount == 0) dp(2) else dp(16)
        lp.bottomMargin = dp(2)
        llList.addView(tv, lp)
    }

    private fun addMonthBanner(ym: YearMonth, fullCount: Int, halfCount: Int): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = roundedBg(0xFFFEF3C7.toInt(), 10f)
        row.setPadding(dp(14), dp(8), dp(12), dp(8))

        val tvMonth = TextView(this)
        tvMonth.text = "${ym.monthValue}月"
        tvMonth.textSize = 15f
        tvMonth.setTypeface(tvMonth.typeface, Typeface.BOLD)
        tvMonth.setTextColor(0xFF92400E.toInt())
        tvMonth.includeFontPadding = false
        row.addView(tvMonth)

        val tvSummary = TextView(this)
        tvSummary.text = "全天 $fullCount 天 · 半天 $halfCount 个半天"
        tvSummary.textSize = 11.5f
        tvSummary.setTextColor(0xFFB45309.toInt())
        tvSummary.gravity = Gravity.END
        tvSummary.includeFontPadding = false
        row.addView(tvSummary, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        lp.bottomMargin = dp(6)
        llList.addView(row, lp)
        return row
    }

    private fun addExplainBox(isFullScope: Boolean, days: List<DayResult>) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = roundedBg(Color.WHITE, 14f)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(12), dp(10), dp(12), dp(10))

        val accent = View(this)
        accent.background = roundedBg(if (isFullScope) 0xFF2563EB.toInt() else 0xFFD97706.toInt(), 2f)
        val accentLp = LinearLayout.LayoutParams(dp(3), dp(14))
        accentLp.marginEnd = dp(7)
        header.addView(accent, accentLp)

        val tvName = TextView(this)
        tvName.text = if (isFullScope) "全天说明" else "半天说明"
        tvName.textSize = 13f
        tvName.setTypeface(tvName.typeface, Typeface.BOLD)
        tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        header.addView(tvName)

        val tvCount = TextView(this)
        tvCount.text = if (isFullScope) "共 ${days.size} 天" else "共 ${days.size} 个半天"
        tvCount.textSize = 12f
        tvCount.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        tvCount.gravity = Gravity.END
        header.addView(tvCount, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(header)

        val headerDivider = View(this)
        headerDivider.setBackgroundColor(0xFFF1F5F9.toInt())
        val hdLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        hdLp.leftMargin = dp(12)
        hdLp.rightMargin = dp(12)
        card.addView(headerDivider, hdLp)

        if (days.isEmpty()) {
            val empty = TextView(this)
            empty.text = "暂无"
            empty.textSize = 12.5f
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
            empty.setPadding(dp(14), dp(11), dp(14), dp(11))
            card.addView(empty)
        } else {
            days.forEachIndexed { idx, d ->
                val row = buildExplainRow(d, isFullScope)
                card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                if (idx < days.size - 1) {
                    val div = View(this)
                    div.setBackgroundColor(0xFFF1F5F9.toInt())
                    val dlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                    dlp.leftMargin = dp(52)
                    dlp.rightMargin = dp(12)
                    card.addView(div, dlp)
                }
            }
        }

        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(8)
        llList.addView(card, lp)
    }

    private fun buildExplainRow(d: DayResult, isFullScope: Boolean): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(8), dp(9), dp(12), dp(9))
        row.background = roundedBg(Color.WHITE, 10f)

        val check = TextView(this)
        check.gravity = Gravity.CENTER
        check.includeFontPadding = false
        check.textSize = 13f
        check.setTypeface(check.typeface, Typeface.BOLD)
        check.visibility = View.GONE
        val checkLp = LinearLayout.LayoutParams(dp(22), dp(22))
        checkLp.marginEnd = dp(4)
        row.addView(check, checkLp)

        val dateCol = LinearLayout(this)
        dateCol.orientation = LinearLayout.VERTICAL
        dateCol.gravity = Gravity.CENTER_HORIZONTAL
        val tvDay = TextView(this)
        tvDay.text = d.localDate.dayOfMonth.toString()
        tvDay.textSize = 17f
        tvDay.setTypeface(tvDay.typeface, Typeface.BOLD)
        tvDay.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        tvDay.includeFontPadding = false
        dateCol.addView(tvDay)
        val tvWeek = TextView(this)
        tvWeek.text = TimeU.weekCn(d.localDate)
        tvWeek.textSize = 10.5f
        tvWeek.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        tvWeek.includeFontPadding = false
        val weekLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        weekLp.topMargin = dp(3)
        dateCol.addView(tvWeek, weekLp)
        row.addView(dateCol, LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT))

        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        val entries = explainEntries(d, isFullScope)
        entries.forEachIndexed { idx, entry ->
            val entryRow = LinearLayout(this)
            entryRow.orientation = LinearLayout.HORIZONTAL
            entryRow.gravity = Gravity.CENTER_VERTICAL

            val tags = LinearLayout(this)
            tags.orientation = LinearLayout.HORIZONTAL
            tags.gravity = Gravity.CENTER_VERTICAL
            entry.tags.forEach { tags.addView(makeTag(it)) }
            entryRow.addView(tags)

            val noteText = entry.note?.trim().orEmpty()
            val tvNote = TextView(this)
            tvNote.text = noteText
            tvNote.textSize = 13.5f
            tvNote.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            tvNote.setLineSpacing(0f, 1.15f)
            tvNote.gravity = Gravity.CENTER_VERTICAL
            val noteLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            noteLp.leftMargin = dp(2)
            entryRow.addView(tvNote, noteLp)

            val entryLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (idx > 0) entryLp.topMargin = dp(7)
            content.addView(entryRow, entryLp)
        }
        val contentLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        contentLp.leftMargin = dp(4)
        row.addView(content, contentLp)

        val dateKey = d.date
        explainRowViews[dateKey] = row
        selectableRows.add(SelectableRow(dateKey, row, check))
        row.setOnLongClickListener { v ->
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
        row.setOnClickListener {
            if (selectionMode) toggleDate(dateKey) else openDayDetail(d.localDate)
        }
        return row
    }

    // ---------------- 情况说明：备注搜索 ----------------

    private fun explainNoteOf(d: DayResult): String =
        d.segments.filter { it.status == Status.EXPLAINED }
            .map { it.note?.trim().orEmpty() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("；")

    private fun parseExplainDayQuery(q: String): Int? {
        val m = Regex("^(\\d{1,2})[日号]?$").matchEntire(q.trim()) ?: return null
        val n = m.groupValues[1].toIntOrNull() ?: return null
        return n.takeIf { it in 1..31 }
    }

    private fun parseExplainWeekdayQuery(q: String): Int? {
        val s = q.trim()
        val rest = when {
            s.startsWith("星期") -> s.removePrefix("星期")
            s.startsWith("礼拜") -> s.removePrefix("礼拜")
            s.startsWith("周") -> s.removePrefix("周")
            else -> return null
        }
        return when (rest) {
            "一" -> 1
            "二" -> 2
            "三" -> 3
            "四" -> 4
            "五" -> 5
            "六" -> 6
            "日", "天", "七" -> 7
            else -> null
        }
    }

    private fun explainMatches(d: DayResult, note: String, q: String): Boolean {
        if (note.contains(q, ignoreCase = true)) return true
        val day = parseExplainDayQuery(q)
        if (day != null && d.localDate.dayOfMonth == day) return true
        val weekday = parseExplainWeekdayQuery(q)
        if (weekday != null && d.localDate.dayOfWeek.value == weekday) return true
        return false
    }

    private fun updateExplainSearch(raw: String) {
        if (type != "explain") return
        btnClearSearch.visibility = if (raw.isNotEmpty()) View.VISIBLE else View.GONE
        val q = raw.trim()
        if (q.isEmpty()) {
            svSearchResults.visibility = View.GONE
            svDetail.visibility = View.VISIBLE
            llSearchResults.removeAllViews()
            return
        }

        val hits = ArrayList<ExplainSearchHit>()
        for (m in explainMonths) {
            for (d in m.full) {
                val note = explainNoteOf(d)
                if (explainMatches(d, note, q)) {
                    hits.add(ExplainSearchHit(d.localDate, true, d, note))
                }
            }
            for (d in m.half) {
                val note = explainNoteOf(d)
                if (explainMatches(d, note, q)) {
                    hits.add(ExplainSearchHit(d.localDate, false, d, note))
                }
            }
        }
        hits.sortBy { it.date }

        svDetail.visibility = View.GONE
        svSearchResults.visibility = View.VISIBLE
        svSearchResults.scrollTo(0, 0)
        llSearchResults.removeAllViews()

        val header = TextView(this)
        header.text = if (hits.isEmpty()) {
            "没有找到与“$q”相关的情况说明"
        } else {
            "找到 ${hits.size} 条 · 点击可定位到当月明细"
        }
        header.textSize = 12.5f
        header.setTextColor(ContextCompat.getColor(this, if (hits.isEmpty()) R.color.text_tertiary else R.color.text_secondary))
        header.setPadding(dp(2), dp(6), dp(2), dp(8))
        llSearchResults.addView(header)

        for (hit in hits) {
            llSearchResults.addView(buildExplainSearchCard(hit, q))
        }
    }

    private fun buildExplainSearchCard(hit: ExplainSearchHit, query: String): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = roundedBg(Color.WHITE, 14f)
        card.setPadding(dp(12), dp(11), dp(12), dp(11))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(8)
        card.layoutParams = lp

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val tvDate = TextView(this)
        tvDate.text = "${hit.date.year}年${hit.date.monthValue}月${hit.date.dayOfMonth}日 · ${TimeU.weekCn(hit.date)}"
        tvDate.textSize = 13.5f
        tvDate.setTypeface(tvDate.typeface, Typeface.BOLD)
        tvDate.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        top.addView(tvDate, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val st = scopeStyle(hit.full)
        val badge = TextView(this)
        badge.text = if (hit.full) "全天" else "半天"
        badge.textSize = 11.5f
        badge.setTypeface(badge.typeface, Typeface.BOLD)
        badge.includeFontPadding = false
        badge.setTextColor(st.fg)
        badge.background = roundedBg(st.bg, 9f)
        badge.setPadding(dp(8), dp(4), dp(8), dp(4))
        top.addView(badge)
        card.addView(top)

        val reasons = hit.day.segments
            .filter { it.status == Status.EXPLAINED }
            .map { it.reason?.trim().orEmpty() }
            .filter { it.isNotBlank() }
            .distinct()
        if (reasons.isNotEmpty()) {
            val tags = LinearLayout(this)
            tags.orientation = LinearLayout.HORIZONTAL
            tags.gravity = Gravity.CENTER_VERTICAL
            for (r in reasons) {
                val rs = reasonStyle(r)
                tags.addView(makeTag(CardTag(r, rs.fg, rs.bg)))
            }
            val tagsLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            tagsLp.topMargin = dp(7)
            card.addView(tags, tagsLp)
        }

        if (hit.note.isNotBlank()) {
            val tvNote = TextView(this)
            tvNote.text = highlightQuery(hit.note, query)
            tvNote.textSize = 13.5f
            tvNote.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            tvNote.setLineSpacing(0f, 1.15f)
            tvNote.gravity = Gravity.CENTER_VERTICAL
            val noteLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            noteLp.topMargin = dp(6)
            card.addView(tvNote, noteLp)
        }

        card.setOnClickListener { jumpToExplainDate(hit.date.toString()) }
        return card
    }

    private fun highlightQuery(text: String, query: String): CharSequence {
        if (query.isEmpty()) return text
        val sp = SpannableString(text)
        var start = text.indexOf(query, 0, ignoreCase = true)
        while (start >= 0) {
            val end = start + query.length
            sp.setSpan(BackgroundColorSpan(0xFFFFE08A.toInt()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            start = text.indexOf(query, end, ignoreCase = true)
        }
        return sp
    }

    private fun jumpToExplainDate(dateKey: String) {
        hideSearchKeyboard()
        etExplainSearch.clearFocus()
        val date = try { LocalDate.parse(dateKey) } catch (_: Exception) { null }
        val row = explainRowViews[dateKey]
        val ymKey = date?.let { YearMonth.from(it) }
        val banner = ymKey?.let { explainMonthBanners[it] }
        val target = row ?: banner ?: return
        val isRow = row != null
        if (etExplainSearch.text.isNotEmpty()) etExplainSearch.setText("")

        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                svDetail.viewTreeObserver.removeOnGlobalLayoutListener(this)
                if (target.parent == null) return
                val locTarget = IntArray(2)
                val locScroll = IntArray(2)
                target.getLocationInWindow(locTarget)
                svDetail.getLocationInWindow(locScroll)
                val targetY = locTarget[1] - locScroll[1] + svDetail.scrollY
                svDetail.scrollTo(0, (targetY - dp(84)).coerceAtLeast(0))
                target.setBackground(roundedBg(0xFFEAF2FF.toInt(), 10f))
                target.postDelayed({
                    if (!selectionMode && target.parent != null) {
                        if (isRow) {
                            if (target === explainRowViews[dateKey]) {
                                target.setBackground(roundedBg(Color.WHITE, 10f))
                            }
                        } else if (ymKey != null && target === explainMonthBanners[ymKey]) {
                            target.setBackground(roundedBg(0xFFFEF3C7.toInt(), 10f))
                        }
                    }
                }, 1800)
            }
        }
        svDetail.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    private fun hideSearchKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etExplainSearch.windowToken, 0)
    }

    // ---------------- 页面数据 ----------------

    private fun render() {
        selectionMode = false
        selectedDates.clear()
        selectableRows.clear()
        llList.removeAllViews()
        tvSelectAll.visibility = View.GONE
        btnDeleteSelected.visibility = View.GONE
        tvDetailHint.visibility = View.GONE

        if (type == "explain") {
            llExplainSearch.visibility = View.VISIBLE
            svSearchResults.visibility = View.GONE
            svDetail.visibility = View.VISIBLE
            if (etExplainSearch.text.isNotEmpty()) etExplainSearch.setText("")
            btnClearSearch.visibility = View.GONE
            tvTitle.text = "情况说明明细"
            tvDetailHint.visibility = View.VISIBLE
            tvDetailHint.text = "搜索备注可快速定位到当月；长按条目可多选删除；点按条目进入当天详情"
            renderAllExplain()
            return
        } else {
            llExplainSearch.visibility = View.GONE
            svSearchResults.visibility = View.GONE
            svDetail.visibility = View.VISIBLE
            if (etExplainSearch.text.isNotEmpty()) etExplainSearch.setText("")
            btnClearSearch.visibility = View.GONE
        }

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

                addInfoSection(
                    "全天出勤 · ${fullDays.size} 天",
                    fullDays.map { d ->
                        val chips = ArrayList<CardTag>()
                        chips.add(successTag("满勤"))
                        if (d.dayStatus == Status.LATE || d.dayStatus == Status.EARLY || d.dayStatus == Status.LATE_EARLY) {
                            chips.add(warnTag(d.dayLabel))
                        }
                        InfoCard(d.localDate, scopeBadge(true), listOf(CardEntry(chips)))
                    }
                )
                addInfoSection(
                    "半天出勤 · ${halfDays.size} 个半天",
                    halfDays.map { d ->
                        val chips = ArrayList<CardTag>()
                        chips.add(successTag("半天满勤"))
                        if (d.dayStatus == Status.LATE || d.dayStatus == Status.EARLY || d.dayStatus == Status.LATE_EARLY) {
                            chips.add(warnTag(d.dayLabel))
                        }
                        when {
                            d.isToday -> chips.add(primaryTag("今天进行中"))
                            d.dayStatus == Status.ABSENT_HALF -> chips.add(dangerTag("另一半天缺勤"))
                            d.dayStatus == Status.EXPLAINED_HALF -> chips.add(slateTag("另一半天已说明"))
                        }
                        InfoCard(d.localDate, scopeBadge(false), listOf(CardEntry(chips)))
                    }
                )
            }

            "hours" -> {
                tvTitle.text = "工时明细"
                val otText = if (s.totalOvertimeMin > 0) " · 加班 ${TimeU.durationCn(s.totalOvertimeMin)}" else ""
                tvSubtitle.text = "$monthPrefix · 总工时 ${String.format(Locale.CHINA, "%.1f", s.totalWorkMin / 60f)} 小时$otText"
                val worked = days.filter { it.totalWorkMin > 0 }
                addInfoSection(
                    "有工时记录 · ${worked.size} 天",
                    worked.map { d ->
                        val hours = String.format(Locale.CHINA, "%.1f", d.totalWorkMin / 60f)
                        val chips = if (d.totalOvertimeMin > 0) {
                            listOf(extraTag("加班 ${TimeU.durationCn(d.totalOvertimeMin)}"))
                        } else {
                            listOf(neutralTag("无加班"))
                        }
                        InfoCard(
                            d.localDate,
                            primaryTag("$hours 小时"),
                            listOf(CardEntry(chips))
                        )
                    }
                )
            }

            "absent" -> {
                tvTitle.text = "缺勤明细"
                tvSubtitle.text = "$monthPrefix · 全天 ${s.absentWholeDays} 天 · 半天 ${s.absentHalfUnits} 个半天 · 迟到 ${s.lateDays} 天 · 早退 ${s.earlyDays} 天"
                val pastWork = days.filter { it.localDate.isBefore(today) && it.workday.isWorkday }
                val fullAbsent = pastWork.filter { it.absentHalf >= 2 }
                val halfAbsent = pastWork.filter { it.absentHalf == 1 }
                val lateDayList = pastWork.filter { d -> d.segments.any { it.lateFlag } }
                val earlyDayList = pastWork.filter { d -> d.segments.any { it.earlyFlag } }

                addInfoSection(
                    "全天缺勤 · ${fullAbsent.size} 天",
                    fullAbsent.map { d ->
                        InfoCard(
                            d.localDate,
                            scopeBadge(true),
                            listOf(CardEntry(listOf(dangerTag("缺勤 1 天（2 个半天）")), missingDetail(d)))
                        )
                    }
                )
                addInfoSection(
                    "半天缺勤 · ${halfAbsent.size} 个半天",
                    halfAbsent.map { d ->
                        InfoCard(
                            d.localDate,
                            scopeBadge(false),
                            listOf(CardEntry(listOf(dangerTag("缺勤半天")), missingDetail(d)))
                        )
                    }
                )
                addInfoSection(
                    "迟到 · ${lateDayList.size} 天（${s.lateCount} 次）",
                    lateDayList.map { d ->
                        val entries = d.segments.filter { it.lateFlag }.map { seg ->
                            CardEntry(listOf(neutralTag(seg.name), warnTag("迟到 ${seg.lateMin} 分钟")))
                        }
                        InfoCard(d.localDate, warnTag("迟到"), entries)
                    }
                )
                addInfoSection(
                    "早退 · ${earlyDayList.size} 天（${s.earlyCount} 次）",
                    earlyDayList.map { d ->
                        val entries = d.segments.filter { it.earlyFlag }.map { seg ->
                            CardEntry(listOf(neutralTag(seg.name), warnTag("早退 ${seg.earlyMin} 分钟")))
                        }
                        InfoCard(d.localDate, warnTag("早退"), entries)
                    }
                )
            }

            "late" -> {
                tvTitle.text = "迟到 / 早退明细"
                tvSubtitle.text = "$monthPrefix · 迟到 ${s.lateDays} 天（${s.lateCount} 次）· 早退 ${s.earlyDays} 天（${s.earlyCount} 次）"
                val pastWork = days.filter { it.localDate.isBefore(today) && it.workday.isWorkday }
                val lateDayList = pastWork.filter { d -> d.segments.any { it.lateFlag } }
                val earlyDayList = pastWork.filter { d -> d.segments.any { it.earlyFlag } }
                addInfoSection(
                    "迟到 · ${lateDayList.size} 天（${s.lateCount} 次）",
                    lateDayList.map { d ->
                        val entries = d.segments.filter { it.lateFlag }.map { seg ->
                            CardEntry(listOf(neutralTag(seg.name), warnTag("迟到 ${seg.lateMin} 分钟")))
                        }
                        InfoCard(d.localDate, warnTag("迟到"), entries)
                    }
                )
                addInfoSection(
                    "早退 · ${earlyDayList.size} 天（${s.earlyCount} 次）",
                    earlyDayList.map { d ->
                        val entries = d.segments.filter { it.earlyFlag }.map { seg ->
                            CardEntry(listOf(neutralTag(seg.name), warnTag("早退 ${seg.earlyMin} 分钟")))
                        }
                        InfoCard(d.localDate, warnTag("早退"), entries)
                    }
                )
            }
        }
    }

    // ---------------- 统一卡片列表 ----------------

    private fun addListHeader(title: String) {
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
    }

    private fun addEmptyPlaceholder() {
        val empty = TextView(this)
        empty.text = "暂无"
        empty.textSize = 13f
        empty.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
        empty.setPadding(dp(4), dp(10), dp(4), dp(10))
        llList.addView(empty)
    }

    private fun makeTag(spec: CardTag): TextView {
        val tv = TextView(this)
        tv.text = spec.text
        tv.textSize = 12f
        tv.setTypeface(tv.typeface, Typeface.BOLD)
        tv.setTextColor(spec.fg)
        tv.includeFontPadding = false
        tv.setPadding(dp(8), dp(4), dp(8), dp(4))
        tv.background = roundedBg(spec.bg, 7f)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.rightMargin = dp(6)
        tv.layoutParams = lp
        return tv
    }

    private fun addInfoSection(title: String, cards: List<InfoCard>) {
        addListHeader(title)
        if (cards.isEmpty()) {
            addEmptyPlaceholder()
            return
        }
        val inflater = LayoutInflater.from(this)
        cards.forEach { card ->
            val item = inflater.inflate(R.layout.item_info_card, llList, false)
            val cardLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            cardLp.bottomMargin = dp(8)
            item.layoutParams = cardLp
            item.background = roundedBg(Color.WHITE, 14f)

            val tvDate = item.findViewById<TextView>(R.id.tvRowDate)
            val tvBadge = item.findViewById<TextView>(R.id.tvCardBadge)
            val llEntries = item.findViewById<LinearLayout>(R.id.llCardEntries)
            val check = item.findViewById<TextView>(R.id.tvRowCheck)

            tvDate.text = TimeU.mdWeekCn(card.date)
            tvBadge.text = card.badge.text
            tvBadge.setTextColor(card.badge.fg)
            tvBadge.background = roundedBg(card.badge.bg, 10f)

            card.entries.forEachIndexed { idx, entry ->
                val entryView = LinearLayout(this)
                entryView.orientation = LinearLayout.VERTICAL
                val entryLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                if (idx > 0) entryLp.topMargin = dp(9)
                entryView.layoutParams = entryLp

                val chips = LinearLayout(this)
                chips.orientation = LinearLayout.HORIZONTAL
                chips.gravity = android.view.Gravity.CENTER_VERTICAL
                entry.tags.forEach { chips.addView(makeTag(it)) }
                entryView.addView(chips)

                if (!entry.note.isNullOrBlank()) {
                    val tvNote = TextView(this)
                    tvNote.text = entry.note
                    tvNote.textSize = 14f
                    tvNote.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
                    tvNote.setLineSpacing(0f, 1.18f)
                    val noteLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    noteLp.topMargin = dp(6)
                    tvNote.layoutParams = noteLp
                    entryView.addView(tvNote)
                }
                llEntries.addView(entryView)
            }

            if (card.selectable) {
                val dateKey = card.date.toString()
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
                    if (selectionMode) toggleDate(dateKey) else openDayDetail(card.date)
                }
            } else {
                item.setOnClickListener { openDayDetail(card.date) }
            }
            llList.addView(item)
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
                r.item.setBackground(roundedBg(0xFFEAF2FF.toInt(), 10f))
            } else {
                r.check.text = ""
                r.check.setTextColor(Color.TRANSPARENT)
                r.check.background = roundedBg(Color.WHITE, 11f, 0xFFCBD5E1.toInt(), 1.5f)
                r.item.setBackground(roundedBg(Color.WHITE, 10f))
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