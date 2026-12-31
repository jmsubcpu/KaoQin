package com.work.kaoqin

import android.app.Application
import com.work.kaoqin.core.HolidayManager
import com.work.kaoqin.core.ShiftType
import com.work.kaoqin.data.Prefs
import com.work.kaoqin.data.Repo
import com.work.kaoqin.data.WebDavAutoSync
import java.time.LocalDate

class App : Application() {
    lateinit var repo: Repo
    lateinit var prefs: Prefs

    override fun onCreate() {
        super.onCreate()
        repo = Repo(this)
        prefs = Prefs(this)
        migrateAdminDefaultTimes()
        HolidayManager.seedIfNeeded(this, repo, prefs)
        try {
            WebDavAutoSync.ensure(this)
        } catch (_: Exception) {
        }
    }

    /** v1.4 首次启动：迁移行政班默认时间，并同步今天及未来还没按新时间保存的考勤快照。 */
    private fun migrateAdminDefaultTimes() {
        if (!prefs.migrateAdminDefaults()) return
        try {
            val oldSummer = listOf(510, 720, 870, 1080)
            val oldWinter = listOf(510, 720, 840, 1050)
            val newSummer = prefs.getTimes(com.work.kaoqin.core.Season.SUMMER, ShiftType.ADMIN)
            val newWinter = prefs.getTimes(com.work.kaoqin.core.Season.WINTER, ShiftType.ADMIN)
            repo.migrateAdminTimes(
                LocalDate.now().toString(),
                oldSummer, oldWinter, newSummer, newWinter
            )
        } catch (_: Exception) {
        }
    }
}