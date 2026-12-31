package com.work.kaoqin.data

import android.content.Context
import com.work.kaoqin.core.Season
import com.work.kaoqin.core.ShiftType
import java.time.LocalDate

class Prefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("kaoqin_prefs", Context.MODE_PRIVATE)

    var season: Season
        get() {
            val def = if (LocalDate.now().monthValue in 5..9) "SUMMER" else "WINTER"
            return Season.of(sp.getString("season", def))
        }
        set(v) { sp.edit().putString("season", v.key).apply() }

    var defaultShift: ShiftType
        get() = ShiftType.of(sp.getString("default_shift", "ADMIN"))
        set(v) { sp.edit().putString("default_shift", v.key).apply() }

    /** bit0=周一 … bit6=周日；默认周一至周五 */
    var weeklyMask: Int
        get() = sp.getInt("weekly_mask", 0b0011111)
        set(v) { sp.edit().putInt("weekly_mask", v).apply() }

    var useStatutory: Boolean
        get() = sp.getBoolean("use_statutory", true)
        set(v) { sp.edit().putBoolean("use_statutory", v).apply() }

    var lateGrace: Int
        get() = sp.getInt("late_grace", 10)
        set(v) { sp.edit().putInt("late_grace", v).apply() }

    var earlyGrace: Int
        get() = sp.getInt("early_grace", 10)
        set(v) { sp.edit().putInt("early_grace", v).apply() }

    /** 应打时间之前多少分钟可打卡，默认 60 */
    var punchBefore: Int
        get() = sp.getInt("punch_before", 60)
        set(v) { sp.edit().putInt("punch_before", v).apply() }

    /** 应打时间之后多少分钟仍可打卡，默认 60 */
    var punchAfter: Int
        get() = sp.getInt("punch_after", 60)
        set(v) { sp.edit().putInt("punch_after", v).apply() }

    var cameraEnabled: Boolean
        get() = sp.getBoolean("camera_enabled", true)
        set(v) { sp.edit().putBoolean("camera_enabled", v).apply() }

    var holidaySeedVersion: Int
        get() = sp.getInt("holiday_seed_version", 0)
        set(v) { sp.edit().putInt("holiday_seed_version", v).apply() }

    var lastHolidayUpdate: Long
        get() = sp.getLong("last_holiday_update", 0L)
        set(v) { sp.edit().putLong("last_holiday_update", v).apply() }

    /** 已经弹过“新的一年缺少节假日数据，是否更新”提示的年份 */
    var holidayPromptYear: Int
        get() = sp.getInt("holiday_prompt_year", 0)
        set(v) { sp.edit().putInt("holiday_prompt_year", v).apply() }

    // ---------------- 自定义班次 ----------------

    var customShiftEnabled: Boolean
        get() = sp.getBoolean("custom_shift_enabled", false)
        set(v) { sp.edit().putBoolean("custom_shift_enabled", v).apply() }

    var customShiftName: String
        get() = sp.getString("custom_shift_name", "自定义班次") ?: "自定义班次"
        set(v) { sp.edit().putString("custom_shift_name", v.trim().ifBlank { "自定义班次" }).apply() }

    /** 自定义班次每天打卡次数：2 或 4 */
    var customSlotCount: Int
        get() = if (sp.getInt("custom_slot_count", 2) == 4) 4 else 2
        set(v) { sp.edit().putInt("custom_slot_count", if (v == 4) 4 else 2).apply() }

    private fun defaultCustomSlotNames(count: Int): List<String> =
        if (count == 4) listOf("上午上班", "上午下班", "下午上班", "下午下班")
        else listOf("上班", "下班")

    var customSlotNames: List<String>
        get() {
            val count = customSlotCount
            val def = defaultCustomSlotNames(count)
            val raw = sp.getString("custom_slot_names", null)
            if (raw != null) {
                val list = raw.split("|")
                return (0 until count).map { i -> list.getOrNull(i)?.trim().orEmpty().ifBlank { def[i] } }
            }
            return def
        }
        set(v) {
            sp.edit().putString("custom_slot_names", v.joinToString("|") { it.replace("|", "").trim().ifBlank { "打卡" } }).apply()
        }

    // ---------------- 班次通用取值（兼容自定义班次） ----------------

    fun slotCountOf(shift: ShiftType): Int =
        if (shift == ShiftType.CUSTOM) customSlotCount else shift.slotCount

    fun segmentCountOf(shift: ShiftType): Int = slotCountOf(shift) / 2

    fun slotNameOf(shift: ShiftType, index: Int): String {
        if (shift != ShiftType.CUSTOM) return shift.slotName(index)
        val names = customSlotNames
        return names.getOrNull(index) ?: when (index) {
            2 -> "下午上班"
            3 -> "下午下班"
            else -> "打卡"
        }
    }

    fun segmentNameOf(shift: ShiftType, seg: Int): String {
        if (shift != ShiftType.CUSTOM) return shift.segmentName(seg)
        return if (customSlotCount == 4) {
            if (seg == 0) "上午段" else "下午段"
        } else "全天"
    }

    fun shiftNameOf(shift: ShiftType): String =
        if (shift == ShiftType.CUSTOM) customShiftName.trim().ifBlank { "自定义班次" }
        else shift.label

    /** 可选择的班次：自定义班次启用后才出现在列表里 */
    fun selectableShifts(): List<ShiftType> =
        if (customShiftEnabled) ShiftType.builtIn + ShiftType.CUSTOM else ShiftType.builtIn

    private fun key(season: Season, shift: ShiftType) = "t_${season.key}_${shift.key}"

    fun getTimes(season: Season, shift: ShiftType): List<Int> {
        val count = slotCountOf(shift)
        val raw = sp.getString(key(season, shift), null)
        if (raw != null) {
            val list = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (list.size == count) return list
        }
        return defaultTimesFor(season, shift)
    }

    private fun defaultTimesFor(season: Season, shift: ShiftType): List<Int> {
        if (shift == ShiftType.CUSTOM) {
            return if (customSlotCount == 4) defaultTimes(season, ShiftType.ADMIN)
            else if (season == Season.SUMMER) listOf(480, 1080) else listOf(480, 1050)
        }
        return defaultTimes(season, shift)
    }

    fun setTimes(season: Season, shift: ShiftType, times: List<Int>) {
        sp.edit().putString(key(season, shift), times.joinToString(",")).apply()
    }

    fun resetTimes() {
        val e = sp.edit()
        for (s in Season.all) for (sh in ShiftType.all) e.remove(key(s, sh))
        e.apply()
    }

    // ---------------- WebDAV 网盘备份 ----------------

    var webdavUrl: String
        get() = sp.getString("webdav_url", "") ?: ""
        set(v) { sp.edit().putString("webdav_url", v.trim()).apply() }

    var webdavUser: String
        get() = sp.getString("webdav_user", "") ?: ""
        set(v) { sp.edit().putString("webdav_user", v.trim()).apply() }

    var webdavPassword: String
        get() = sp.getString("webdav_password", "") ?: ""
        set(v) { sp.edit().putString("webdav_password", v).apply() }

    var webdavDir: String
        get() = sp.getString("webdav_dir", "KaoQinBackup") ?: "KaoQinBackup"
        set(v) { sp.edit().putString("webdav_dir", v.trim().trim('/')).apply() }

    var webdavLastBackupAt: Long
        get() = sp.getLong("webdav_last_backup_at", 0L)
        set(v) { sp.edit().putLong("webdav_last_backup_at", v).apply() }

    var webdavLastBackupName: String
        get() = sp.getString("webdav_last_backup_name", "") ?: ""
        set(v) { sp.edit().putString("webdav_last_backup_name", v).apply() }

    /** WebDAV 自动同步周期：off / day / week / month */
    var webdavAutoSync: String
        get() = sp.getString("webdav_auto_sync", WEBDAV_SYNC_OFF) ?: WEBDAV_SYNC_OFF
        set(v) {
            val value = if (v in WEBDAV_SYNC_MODES) v else WEBDAV_SYNC_OFF
            sp.edit().putString("webdav_auto_sync", value).apply()
        }

    var webdavLastAutoSyncAt: Long
        get() = sp.getLong("webdav_last_auto_sync_at", 0L)
        set(v) { sp.edit().putLong("webdav_last_auto_sync_at", v).apply() }

    var webdavLastAutoSyncError: String
        get() = sp.getString("webdav_last_auto_sync_error", "") ?: ""
        set(v) { sp.edit().putString("webdav_last_auto_sync_error", v).apply() }

    fun webdavConfig(): WebDavConfig = WebDavConfig(
        serverUrl = webdavUrl,
        username = webdavUser,
        password = webdavPassword,
        directory = webdavDir
    )

    /**
     * 调整行政班默认时间：
     * 上午 08:30–12:00 不变；下午 夏季 15:00–18:30、冬季 14:30–18:00。
     * 如果旧版默认值曾被保存进偏好（等于旧默认），清掉让它回落到新默认；用户自己改过的时间保留。
     * @return true 表示本次首次执行了迁移
     */
    fun migrateAdminDefaults(): Boolean {
        if (sp.getBoolean("admin_defaults_v14", false)) return false
        val e = sp.edit()
        if (sp.getString("t_SUMMER_ADMIN", null) == "510,720,870,1080") e.remove("t_SUMMER_ADMIN")
        if (sp.getString("t_WINTER_ADMIN", null) == "510,720,840,1050") e.remove("t_WINTER_ADMIN")
        e.putBoolean("admin_defaults_v14", true).apply()
        return true
    }

    /** 备份用：导出全部偏好键值（排除只属于本机的网盘账号和密码）。 */
    fun snapshotAll(): Map<String, Any?> =
        sp.all.filterKeys { !it.startsWith(WEBDAV_KEY_PREFIX) }

    /** 恢复用：清空后写回偏好键值；保留本机的 WebDAV 配置，避免恢复后还要重填。 */
    fun restoreAll(data: Map<String, Any?>) {
        val keepWebdav = sp.all.filterKeys { it.startsWith(WEBDAV_KEY_PREFIX) }
        val e = sp.edit()
        e.clear()
        for ((k, v) in keepWebdav) putValue(e, k, v)
        for ((k, v) in data) putValue(e, k, v)
        e.apply()
    }

    private fun putValue(e: android.content.SharedPreferences.Editor, k: String, v: Any?) {
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v)
            is String -> e.putString(k, v)
        }
    }

    companion object {
        private const val WEBDAV_KEY_PREFIX = "webdav_"

        const val WEBDAV_SYNC_OFF = "off"
        const val WEBDAV_SYNC_DAY = "day"
        const val WEBDAV_SYNC_WEEK = "week"
        const val WEBDAV_SYNC_MONTH = "month"
        val WEBDAV_SYNC_MODES = setOf(WEBDAV_SYNC_OFF, WEBDAV_SYNC_DAY, WEBDAV_SYNC_WEEK, WEBDAV_SYNC_MONTH)

        fun defaultTimes(season: Season, shift: ShiftType): List<Int> = when (shift) {
            ShiftType.ADMIN ->
                if (season == Season.SUMMER) listOf(510, 720, 900, 1110)   // 08:30–12:00 / 15:00–18:30
                else listOf(510, 720, 870, 1080)                            // 08:30–12:00 / 14:30–18:00
            ShiftType.DAY ->
                if (season == Season.SUMMER) listOf(480, 1080)              // 08:00–18:00
                else listOf(480, 1050)                                      // 08:00–17:30
            ShiftType.NIGHT -> listOf(1200, 480)                            // 20:00–次日 08:00
            ShiftType.CUSTOM ->
                if (season == Season.SUMMER) listOf(480, 1080) else listOf(480, 1050)
        }
    }
}