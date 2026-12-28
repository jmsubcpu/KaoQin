package com.work.kaoqin.core

import android.content.Context
import com.work.kaoqin.data.Holiday
import com.work.kaoqin.data.Prefs
import com.work.kaoqin.data.Repo
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

data class WorkdayInfo(val isWorkday: Boolean, val source: String, val detail: String)

data class HolidayUpdateResult(
    val updated: List<Pair<Int, Int>>,
    val notPublished: List<Int>,
    val failed: List<Int>
) {
    val hasUpdates: Boolean get() = updated.isNotEmpty()

    /** 给设置页和更新结果弹窗使用的说明文字 */
    fun summaryText(): String {
        val lines = ArrayList<String>()
        if (updated.isNotEmpty()) {
            lines.add("已更新：" + updated.joinToString("、") { "${it.first} 年 ${it.second} 条" })
        }
        if (notPublished.isNotEmpty()) {
            lines.add("尚未公布：" + notPublished.joinToString("、") { "${it} 年" } + "（通常在前一年年底公布）")
        }
        if (failed.isNotEmpty()) {
            lines.add("获取失败：" + failed.joinToString("、") { "${it} 年" } + "（请检查网络后重试）")
        }
        if (updated.isEmpty()) {
            lines.add("已有节假日数据不受影响")
        }
        return lines.joinToString("\n")
    }
}

object HolidayManager {
    const val SEED_VERSION = 1

    private sealed class FetchOutcome {
        data class Success(val items: List<Holiday>) : FetchOutcome()
        object NotPublished : FetchOutcome()
        object Failed : FetchOutcome()
    }

    /** 首次启动时把内置的 2025–2027 节假日数据写入数据库。 */
    fun seedIfNeeded(context: Context, repo: Repo, prefs: Prefs) {
        if (prefs.holidaySeedVersion >= SEED_VERSION && repo.countHolidays() > 0) return
        try {
            val text = context.assets.open("holidays.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val list = ArrayList<Holiday>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(Holiday(o.getString("date"), o.getString("name"), o.getBoolean("isOff")))
            }
            if (list.isNotEmpty()) {
                repo.insertHolidays(list)
                prefs.holidaySeedVersion = SEED_VERSION
            }
        } catch (_: Exception) {
        }
    }

    /**
     * 优先级：手动调整 > 法定节假日（含调休）> 每周固定工作日。
     */
    fun workdayInfo(date: LocalDate, prefs: Prefs, repo: Repo): WorkdayInfo {
        val ds = date.toString()
        val ov = repo.getOverride(ds)
        if (ov != null) {
            return WorkdayInfo(ov.isWorkday, "手动调整", if (ov.isWorkday) "手动设为工作日" else "手动设为休息日")
        }
        if (prefs.useStatutory) {
            val h = repo.getHoliday(ds)
            if (h != null) {
                return if (h.isOff) WorkdayInfo(false, "法定节假日", "${h.name} · 法定节假日")
                else WorkdayInfo(true, "调休上班", "${h.name} · 调休上班日")
            }
        }
        val bit = 1 shl (date.dayOfWeek.value - 1)
        val work = (prefs.weeklyMask and bit) != 0
        return WorkdayInfo(work, "每周工作日", if (work) "工作日" else "休息日")
    }

    fun isWorkday(date: LocalDate, prefs: Prefs, repo: Repo): Boolean = workdayInfo(date, prefs, repo).isWorkday

    /**
     * 在线更新节假日数据，阻塞调用，请在子线程执行。
     * 数据源：holiday-cn（GitHub 公开日历）
     * 会区分：更新成功 / 官方尚未公布 / 网络获取失败。
     */
    fun updateFromNetwork(years: List<Int>, repo: Repo, prefs: Prefs): HolidayUpdateResult {
        val updated = ArrayList<Pair<Int, Int>>()
        val notPublished = ArrayList<Int>()
        val failed = ArrayList<Int>()
        for (y in years) {
            when (val outcome = fetchYear(y)) {
                is FetchOutcome.Success -> {
                    repo.replaceHolidaysYear(y, outcome.items)
                    updated.add(y to outcome.items.size)
                }
                FetchOutcome.NotPublished -> notPublished.add(y)
                FetchOutcome.Failed -> failed.add(y)
            }
        }
        if (updated.isNotEmpty()) {
            prefs.lastHolidayUpdate = System.currentTimeMillis()
        }
        return HolidayUpdateResult(updated, notPublished, failed)
    }

    private fun fetchYear(year: Int): FetchOutcome {
        val urls = listOf(
            "https://cdn.jsdelivr.net/gh/NateScarlet/holiday-cn@master/$year.json",
            "https://fastly.jsdelivr.net/gh/NateScarlet/holiday-cn@master/$year.json",
            "https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/$year.json"
        )
        var sawNotFound = false
        var sawEmptyDays = false
        for (u in urls) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(u).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 10000
                conn.setRequestProperty("Accept", "application/json")
                val code = conn.responseCode
                if (code == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = try {
                        JSONObject(text)
                    } catch (_: Exception) {
                        continue
                    }
                    val arr = json.optJSONArray("days")
                    if (arr == null) continue
                    if (arr.length() == 0) {
                        sawEmptyDays = true
                        continue
                    }
                    val list = ArrayList<Holiday>()
                    var ok = true
                    for (i in 0 until arr.length()) {
                        try {
                            val o = arr.getJSONObject(i)
                            list.add(Holiday(o.getString("date"), o.optString("name", ""), o.optBoolean("isOffDay", false)))
                        } catch (_: Exception) {
                            ok = false
                            break
                        }
                    }
                    if (ok && list.isNotEmpty()) return FetchOutcome.Success(list)
                } else if (code == 404) {
                    sawNotFound = true
                }
            } catch (_: Exception) {
            } finally {
                try { conn?.disconnect() } catch (_: Exception) { }
            }
        }
        return if (sawNotFound || sawEmptyDays) FetchOutcome.NotPublished else FetchOutcome.Failed
    }

    /**
     * 导入本地节假日 JSON 文件。
     * 支持两种格式：
     * 1) holiday-cn 年份文件：{"days":[{"date":"2028-01-01","name":"元旦","isOffDay":true}, ...]}
     * 2) 本应用内置格式： [{"date":"2028-01-01","name":"元旦","isOff":true}, ...]
     * 按日期里的年份整年替换，导入成功返回摘要文字。
     */
    fun importFromJson(text: String, repo: Repo): String {
        val clean = text.trim().removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) throw IllegalArgumentException("文件内容为空")
        val arr: JSONArray = when {
            clean.startsWith("[") -> JSONArray(clean)
            clean.startsWith("{") -> JSONObject(clean).optJSONArray("days")
                ?: throw IllegalArgumentException("文件里没有 days 数组")
            else -> throw IllegalArgumentException("不是有效的 JSON 文件")
        }
        if (arr.length() == 0) throw IllegalArgumentException("文件里没有节假日数据")

        val byDate = LinkedHashMap<String, Holiday>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: throw IllegalArgumentException("第 ${i + 1} 条数据格式不对")
            val dateStr = o.optString("date", "").trim()
            val date = try {
                LocalDate.parse(dateStr)
            } catch (_: Exception) {
                throw IllegalArgumentException("第 ${i + 1} 条日期不正确（应为 YYYY-MM-DD）")
            }
            if (!o.has("isOff") && !o.has("isOffDay")) {
                throw IllegalArgumentException("第 ${i + 1} 条缺少 isOff 或 isOffDay")
            }
            val isOff = if (o.has("isOff")) o.optBoolean("isOff", false) else o.optBoolean("isOffDay", false)
            val name = o.optString("name", "").trim().ifBlank { if (isOff) "法定节假日" else "调休上班" }
            val ds = date.toString()
            byDate[ds] = Holiday(ds, name, isOff)
        }
        if (byDate.isEmpty()) throw IllegalArgumentException("文件里没有节假日数据")

        val byYear = byDate.values.groupBy { it.date.substring(0, 4).toInt() }
        for ((year, items) in byYear) {
            repo.replaceHolidaysYear(year, items)
        }
        return "导入成功：" + byYear.keys.sorted().joinToString("、") { y ->
            "$y 年 ${byYear[y]?.size ?: 0} 条"
        }
    }
}