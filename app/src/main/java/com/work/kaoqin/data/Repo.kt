package com.work.kaoqin.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.work.kaoqin.core.Season
import com.work.kaoqin.core.ShiftType
import java.io.File

class DbSnapshot(
    val dayMeta: List<DayMeta>,
    val punches: List<Punch>,
    val absences: List<Absence>,
    val holidays: List<Holiday>,
    val overrides: List<DayOverride>
)

class Repo(context: Context) {

    private val helper = DbHelper(context.applicationContext)
    private val db: SQLiteDatabase get() = helper.writableDatabase

    fun getPunches(date: String): List<Punch> {
        val list = mutableListOf<Punch>()
        db.rawQuery(
            "SELECT id,date,slot,time,photo,source FROM punches WHERE date=? ORDER BY time ASC, id ASC",
            arrayOf(date)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Punch(
                        id = c.getLong(0),
                        date = c.getString(1),
                        slot = c.getInt(2),
                        time = c.getLong(3),
                        photo = if (c.isNull(4)) null else c.getString(4),
                        source = c.getString(5)
                    )
                )
            }
        }
        return list
    }

    fun addPunch(date: String, slot: Int, time: Long, photo: String?, source: String): Long {
        val v = ContentValues()
        v.put("date", date)
        v.put("slot", slot)
        v.put("time", time)
        if (photo != null) v.put("photo", photo) else v.putNull("photo")
        v.put("source", source)
        return db.insert("punches", null, v)
    }

    fun updatePunchPhoto(id: Long, photo: String?) {
        val v = ContentValues()
        if (photo != null) v.put("photo", photo) else v.putNull("photo")
        db.update("punches", v, "id=?", arrayOf(id.toString()))
    }

    fun deletePunch(id: Long) {
        db.delete("punches", "id=?", arrayOf(id.toString()))
    }

    /** 统计打卡时间早于 beforeTime（毫秒时间戳）的照片数量和占用空间。 */
    fun getPastPhotoUsage(beforeTime: Long): PhotoUsage {
        var count = 0
        var bytes = 0L
        db.rawQuery(
            "SELECT photo FROM punches WHERE time<? AND photo IS NOT NULL AND photo<>''",
            arrayOf(beforeTime.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val path = c.getString(0) ?: continue
                count++
                val f = File(path)
                if (f.exists() && f.isFile) bytes += f.length()
            }
        }
        return PhotoUsage(count, bytes)
    }

    /**
     * 删除打卡时间早于 beforeTime（毫秒时间戳）的打卡照片文件，并清空对应打卡记录的 photo 字段。
     * 只删除照片，不删除任何打卡记录；返回已清理的照片记录数及实际释放的字节数。
     */
    fun deletePastPhotos(beforeTime: Long): PhotoUsage {
        val targets = ArrayList<Pair<Long, String>>()
        db.rawQuery(
            "SELECT id,photo FROM punches WHERE time<? AND photo IS NOT NULL AND photo<>''",
            arrayOf(beforeTime.toString())
        ).use { c ->
            while (c.moveToNext()) {
                targets.add(c.getLong(0) to c.getString(1))
            }
        }
        if (targets.isEmpty()) return PhotoUsage(0, 0)

        val d = db
        d.beginTransaction()
        try {
            for ((id, _) in targets) {
                val v = ContentValues()
                v.putNull("photo")
                d.update("punches", v, "id=?", arrayOf(id.toString()))
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }

        var freed = 0L
        val dirs = HashSet<File>()
        for ((_, path) in targets) {
            val f = File(path)
            if (f.exists() && f.isFile) {
                val len = f.length()
                if (f.delete()) freed += len
            }
            f.parentFile?.let { dirs.add(it) }
        }
        // 顺手删掉已经变空的月份目录（不删 photos 根目录）
        for (dir in dirs) {
            try {
                val children = dir.list()
                if (dir.name != "photos" && children != null && children.isEmpty()) dir.delete()
            } catch (_: Exception) {
            }
        }
        return PhotoUsage(targets.size, freed)
    }

    fun getDayMeta(date: String): DayMeta? {
        db.rawQuery("SELECT shift,season,times FROM day_meta WHERE date=?", arrayOf(date)).use { c ->
            if (c.moveToNext()) {
                val times = c.getString(2).split(",").mapNotNull { it.trim().toIntOrNull() }
                return DayMeta(date, ShiftType.of(c.getString(0)), Season.of(c.getString(1)), times)
            }
        }
        return null
    }

    fun saveDayMeta(meta: DayMeta) {
        val v = ContentValues()
        v.put("date", meta.date)
        v.put("shift", meta.shift.key)
        v.put("season", meta.season.key)
        v.put("times", meta.times.joinToString(","))
        db.insertWithOnConflict("day_meta", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getAbsence(date: String, segment: Int): Absence? {
        db.rawQuery("SELECT reason,note FROM absences WHERE date=? AND segment=?", arrayOf(date, segment.toString())).use { c ->
            if (c.moveToNext()) return Absence(date, segment, c.getString(0), c.getString(1) ?: "")
        }
        return null
    }

    fun getAbsences(date: String): Map<Int, Absence> {
        val map = mutableMapOf<Int, Absence>()
        db.rawQuery("SELECT segment,reason,note FROM absences WHERE date=?", arrayOf(date)).use { c ->
            while (c.moveToNext()) {
                map[c.getInt(0)] = Absence(date, c.getInt(0), c.getString(1), c.getString(2) ?: "")
            }
        }
        return map
    }

    fun saveAbsence(a: Absence) {
        val v = ContentValues()
        v.put("date", a.date)
        v.put("segment", a.segment)
        v.put("reason", a.reason)
        v.put("note", a.note)
        db.insertWithOnConflict("absences", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteAbsence(date: String, segment: Int) {
        db.delete("absences", "date=? AND segment=?", arrayOf(date, segment.toString()))
    }

    /** 删除若干日期的全部缺勤 / 请假说明（用于情况说明明细里的多选删除）。 */
    fun deleteAbsencesByDates(dates: Collection<String>) {
        if (dates.isEmpty()) return
        val d = db
        d.beginTransaction()
        try {
            for (date in dates) d.delete("absences", "date=?", arrayOf(date))
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    /** 所有填写过缺勤 / 请假说明的日期（升序），用于按月份展示全部情况说明。 */
    fun getAbsenceDates(): List<String> {
        val list = ArrayList<String>()
        db.rawQuery("SELECT DISTINCT date FROM absences ORDER BY date ASC", null).use { c ->
            while (c.moveToNext()) list.add(c.getString(0))
        }
        return list
    }

    /** 最早有考勤记录（快照 / 打卡 / 情况说明）的日期，用于导出全部考勤记录。 */
    fun getEarliestRecordDate(): String? {
        var earliest: String? = null
        for (table in listOf("day_meta", "punches", "absences")) {
            db.rawQuery("SELECT MIN(date) FROM $table", null).use { c ->
                if (c.moveToNext() && !c.isNull(0)) {
                    val v = c.getString(0)
                    val cur = earliest
                    if (v != null && (cur == null || v < cur)) earliest = v
                }
            }
        }
        return earliest
    }

    fun getHoliday(date: String): Holiday? {
        db.rawQuery("SELECT name,is_off FROM holidays WHERE date=?", arrayOf(date)).use { c ->
            if (c.moveToNext()) return Holiday(date, c.getString(0), c.getInt(1) == 1)
        }
        return null
    }

    fun countHolidays(): Int {
        db.rawQuery("SELECT COUNT(*) FROM holidays", null).use { c ->
            if (c.moveToNext()) return c.getInt(0)
        }
        return 0
    }

    fun getHolidayYears(): List<Int> {
        val set = sortedSetOf<Int>()
        db.rawQuery("SELECT DISTINCT substr(date,1,4) FROM holidays", null).use { c ->
            while (c.moveToNext()) c.getString(0).toIntOrNull()?.let { set.add(it) }
        }
        return set.toList()
    }

    fun replaceHolidaysYear(year: Int, items: List<Holiday>) {
        val d = db
        d.beginTransaction()
        try {
            d.delete("holidays", "date LIKE ?", arrayOf("$year%"))
            for (h in items) {
                val v = ContentValues()
                v.put("date", h.date)
                v.put("name", h.name)
                v.put("is_off", if (h.isOff) 1 else 0)
                d.insertWithOnConflict("holidays", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    fun insertHolidays(items: List<Holiday>) {
        val d = db
        d.beginTransaction()
        try {
            for (h in items) {
                val v = ContentValues()
                v.put("date", h.date)
                v.put("name", h.name)
                v.put("is_off", if (h.isOff) 1 else 0)
                d.insertWithOnConflict("holidays", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    fun getOverride(date: String): DayOverride? {
        db.rawQuery("SELECT is_workday FROM overrides WHERE date=?", arrayOf(date)).use { c ->
            if (c.moveToNext()) return DayOverride(date, c.getInt(0) == 1)
        }
        return null
    }

    fun setOverride(o: DayOverride) {
        val v = ContentValues()
        v.put("date", o.date)
        v.put("is_workday", if (o.isWorkday) 1 else 0)
        db.insertWithOnConflict("overrides", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun clearOverride(date: String) {
        db.delete("overrides", "date=?", arrayOf(date))
    }

    /**
     * v1.4 默认时间迁移：把今天及未来日期中仍保存着“旧行政班默认时间”的快照改成新时间。
     * 过去日期不改（保留历史口径）；用户自己改过的时间不会等于旧默认值，因此不会被动到。
     */
    fun migrateAdminTimes(
        today: String,
        oldSummer: List<Int>, oldWinter: List<Int>,
        newSummer: List<Int>, newWinter: List<Int>
    ) {
        val d = db
        d.beginTransaction()
        try {
            d.execSQL(
                "UPDATE day_meta SET times=? WHERE shift='ADMIN' AND season='SUMMER' AND date>=? AND times=?",
                arrayOf(newSummer.joinToString(","), today, oldSummer.joinToString(","))
            )
            d.execSQL(
                "UPDATE day_meta SET times=? WHERE shift='ADMIN' AND season='WINTER' AND date>=? AND times=?",
                arrayOf(newWinter.joinToString(","), today, oldWinter.joinToString(","))
            )
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    // ---------------- 备份 / 恢复 ----------------

    fun dumpAll(): DbSnapshot {
        val metaList = mutableListOf<DayMeta>()
        db.rawQuery("SELECT date,shift,season,times FROM day_meta ORDER BY date ASC", null).use { c ->
            while (c.moveToNext()) {
                val times = c.getString(3).split(",").mapNotNull { it.trim().toIntOrNull() }
                metaList.add(DayMeta(c.getString(0), ShiftType.of(c.getString(1)), Season.of(c.getString(2)), times))
            }
        }
        val punchList = mutableListOf<Punch>()
        db.rawQuery("SELECT id,date,slot,time,photo,source FROM punches ORDER BY date ASC, time ASC, id ASC", null).use { c ->
            while (c.moveToNext()) {
                punchList.add(
                    Punch(
                        id = c.getLong(0),
                        date = c.getString(1),
                        slot = c.getInt(2),
                        time = c.getLong(3),
                        photo = if (c.isNull(4)) null else c.getString(4),
                        source = c.getString(5)
                    )
                )
            }
        }
        val absList = mutableListOf<Absence>()
        db.rawQuery("SELECT date,segment,reason,note FROM absences ORDER BY date ASC, segment ASC", null).use { c ->
            while (c.moveToNext()) {
                absList.add(Absence(c.getString(0), c.getInt(1), c.getString(2), c.getString(3) ?: ""))
            }
        }
        val holList = mutableListOf<Holiday>()
        db.rawQuery("SELECT date,name,is_off FROM holidays ORDER BY date ASC", null).use { c ->
            while (c.moveToNext()) {
                holList.add(Holiday(c.getString(0), c.getString(1), c.getInt(2) == 1))
            }
        }
        val ovList = mutableListOf<DayOverride>()
        db.rawQuery("SELECT date,is_workday FROM overrides ORDER BY date ASC", null).use { c ->
            while (c.moveToNext()) {
                ovList.add(DayOverride(c.getString(0), c.getInt(1) == 1))
            }
        }
        return DbSnapshot(metaList, punchList, absList, holList, ovList)
    }

    fun restoreAll(snap: DbSnapshot) {
        val d = db
        d.beginTransaction()
        try {
            d.delete("punches", null, null)
            d.delete("day_meta", null, null)
            d.delete("absences", null, null)
            d.delete("overrides", null, null)
            d.delete("holidays", null, null)

            for (m in snap.dayMeta) {
                val v = ContentValues()
                v.put("date", m.date)
                v.put("shift", m.shift.key)
                v.put("season", m.season.key)
                v.put("times", m.times.joinToString(","))
                d.insertWithOnConflict("day_meta", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            for (p in snap.punches) {
                val v = ContentValues()
                v.put("date", p.date)
                v.put("slot", p.slot)
                v.put("time", p.time)
                if (p.photo != null) v.put("photo", p.photo) else v.putNull("photo")
                v.put("source", p.source)
                d.insert("punches", null, v)
            }
            for (a in snap.absences) {
                val v = ContentValues()
                v.put("date", a.date)
                v.put("segment", a.segment)
                v.put("reason", a.reason)
                v.put("note", a.note)
                d.insertWithOnConflict("absences", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            for (h in snap.holidays) {
                val v = ContentValues()
                v.put("date", h.date)
                v.put("name", h.name)
                v.put("is_off", if (h.isOff) 1 else 0)
                d.insertWithOnConflict("holidays", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            for (o in snap.overrides) {
                val v = ContentValues()
                v.put("date", o.date)
                v.put("is_workday", if (o.isWorkday) 1 else 0)
                d.insertWithOnConflict("overrides", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }
}