package com.work.kaoqin.data

import android.content.Context
import android.util.Base64
import com.work.kaoqin.core.Season
import com.work.kaoqin.core.ShiftType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 整机备份 / 恢复：把全部设置（SharedPreferences）+ 5 张数据表 + 打卡照片（Base64）
 * 打包成一个 JSON 文件，导出到用户选择的位置；导入时覆盖当前全部数据。
 */
object BackupManager {

    private const val APP_TAG = "KaoQin"
    private const val FORMAT = 1

    fun buildJson(ctx: Context, repo: Repo, prefs: Prefs): String {
        val snap = repo.dumpAll()
        val root = JSONObject()
        root.put("app", APP_TAG)
        root.put("format", FORMAT)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("exportedAtText", java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA).format(java.util.Date()))

        val prefsObj = JSONObject()
        for ((k, v) in prefs.snapshotAll()) {
            when (v) {
                is Boolean -> prefsObj.put(k, v)
                is Int -> prefsObj.put(k, v)
                is Long -> prefsObj.put(k, v)
                is Float -> prefsObj.put(k, v.toDouble())
                is String -> prefsObj.put(k, v)
            }
        }
        root.put("prefs", prefsObj)

        val tables = JSONObject()

        val metaArr = JSONArray()
        for (m in snap.dayMeta) {
            val o = JSONObject()
            o.put("date", m.date)
            o.put("shift", m.shift.key)
            o.put("season", m.season.key)
            o.put("times", m.times.joinToString(","))
            metaArr.put(o)
        }
        tables.put("day_meta", metaArr)

        val punchArr = JSONArray()
        for (p in snap.punches) {
            val o = JSONObject()
            o.put("date", p.date)
            o.put("slot", p.slot)
            o.put("time", p.time)
            o.put("source", p.source)
            val b64 = readPhotoBase64(p.photo)
            if (b64 != null) {
                o.put("photo_b64", b64)
                o.put("photo_ext", "jpg")
            }
            punchArr.put(o)
        }
        tables.put("punches", punchArr)

        val absArr = JSONArray()
        for (a in snap.absences) {
            val o = JSONObject()
            o.put("date", a.date)
            o.put("segment", a.segment)
            o.put("reason", a.reason)
            o.put("note", a.note)
            absArr.put(o)
        }
        tables.put("absences", absArr)

        val holArr = JSONArray()
        for (h in snap.holidays) {
            val o = JSONObject()
            o.put("date", h.date)
            o.put("name", h.name)
            o.put("is_off", h.isOff)
            holArr.put(o)
        }
        tables.put("holidays", holArr)

        val ovArr = JSONArray()
        for (o in snap.overrides) {
            val j = JSONObject()
            j.put("date", o.date)
            j.put("is_workday", o.isWorkday)
            ovArr.put(j)
        }
        tables.put("overrides", ovArr)

        root.put("tables", tables)
        return root.toString()
    }

    /** 导入备份，成功返回 null，失败返回中文错误信息。 */
    fun restore(ctx: Context, repo: Repo, prefs: Prefs, json: String): String? {
        val photosDir = File(ctx.filesDir, "photos")
        val tmpPhotos = File(ctx.filesDir, "photos_restore_tmp")
        return try {
            val root = JSONObject(json)
            if (root.optString("app") != APP_TAG) return "不是考勤打卡的备份文件"
            val fmt = root.optInt("format", 0)
            if (fmt < 1 || fmt > FORMAT) return "备份文件版本不支持（format=$fmt）"

            val prefsMap = mutableMapOf<String, Any?>()
            root.optJSONObject("prefs")?.let { po ->
                val keys = po.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = po.opt(k)
                    when (v) {
                        is Boolean -> prefsMap[k] = v
                        is Int -> prefsMap[k] = v
                        is Long -> prefsMap[k] = v
                        is Double -> prefsMap[k] = v.toLong()
                        is String -> prefsMap[k] = v
                    }
                }
            }

            val tables = root.optJSONObject("tables") ?: JSONObject()

            val dayMeta = mutableListOf<DayMeta>()
            tables.optJSONArray("day_meta")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val times = o.optString("times", "").split(",").mapNotNull { it.trim().toIntOrNull() }
                    if (o.optString("date", "").isBlank() || times.isEmpty()) continue
                    dayMeta.add(DayMeta(o.getString("date"), ShiftType.of(o.optString("shift")), Season.of(o.optString("season")), times))
                }
            }

            // 照片先解到临时目录，全部解析成功后再替换正式目录，避免导入失败把旧照片删掉
            try {
                if (tmpPhotos.exists()) tmpPhotos.deleteRecursively()
            } catch (_: Exception) {
            }
            tmpPhotos.mkdirs()

            val parsedPunches = mutableListOf<Array<Any?>>()
            tables.optJSONArray("punches")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val date = o.optString("date", "")
                    if (date.isBlank()) continue
                    val slot = o.optInt("slot", 0)
                    val time = o.optLong("time", 0L)
                    val source = o.optString("source", "NORMAL").ifBlank { "NORMAL" }
                    var relPath: String? = null
                    val b64 = if (o.has("photo_b64") && !o.isNull("photo_b64")) o.optString("photo_b64", "") else ""
                    if (b64.isNotEmpty()) {
                        try {
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            val ym = if (date.length >= 7) date.substring(0, 7) else "other"
                            val dir = File(tmpPhotos, ym)
                            dir.mkdirs()
                            val name = "p_${date}_${slot}_${time}_$i.jpg"
                            File(dir, name).writeBytes(bytes)
                            relPath = "$ym/$name"
                        } catch (_: Exception) {
                            relPath = null
                        }
                    }
                    parsedPunches.add(arrayOf(date, slot, time, source, relPath))
                }
            }

            val absences = mutableListOf<Absence>()
            tables.optJSONArray("absences")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val date = o.optString("date", "")
                    if (date.isBlank()) continue
                    absences.add(
                        Absence(
                            date = date,
                            segment = o.optInt("segment", 0),
                            reason = o.optString("reason", ""),
                            note = o.optString("note", "")
                        )
                    )
                }
            }

            val holidays = mutableListOf<Holiday>()
            tables.optJSONArray("holidays")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val date = o.optString("date", "")
                    if (date.isBlank()) continue
                    holidays.add(Holiday(date, o.optString("name", ""), o.optBoolean("is_off", false)))
                }
            }

            val overrides = mutableListOf<DayOverride>()
            tables.optJSONArray("overrides")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val date = o.optString("date", "")
                    if (date.isBlank()) continue
                    overrides.add(DayOverride(date, o.optBoolean("is_workday", false)))
                }
            }

            // 替换正式照片目录
            if (photosDir.exists()) photosDir.deleteRecursively()
            if (!tmpPhotos.renameTo(photosDir)) {
                tmpPhotos.copyRecursively(photosDir, overwrite = true)
                tmpPhotos.deleteRecursively()
            }
            photosDir.mkdirs()

            val punches = parsedPunches.map { p ->
                val rel = p[4] as String?
                Punch(
                    id = 0L,
                    date = p[0] as String,
                    slot = p[1] as Int,
                    time = p[2] as Long,
                    photo = rel?.let { File(photosDir, it).absolutePath },
                    source = p[3] as String
                )
            }

            repo.restoreAll(DbSnapshot(dayMeta, punches, absences, holidays, overrides))
            prefs.restoreAll(prefsMap)
            null
        } catch (e: Exception) {
            try {
                if (tmpPhotos.exists()) tmpPhotos.deleteRecursively()
            } catch (_: Exception) {
            }
            "导入失败：${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun readPhotoBase64(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return try {
            val f = File(path)
            if (!f.exists() || f.length() <= 0L || f.length() > 2_000_000L) null
            else Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }
}