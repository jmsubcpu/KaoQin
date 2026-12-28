package com.work.kaoqin.ui

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.work.kaoqin.App
import com.work.kaoqin.R
import com.work.kaoqin.core.HolidayManager
import java.time.LocalDate

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        applyEdgeToEdge(findViewById(R.id.mainRoot), true)

        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragmentContainer, HomeFragment())
                .commit()
        }
        nav.setOnItemSelectedListener { item ->
            val f: Fragment = when (item.itemId) {
                R.id.nav_stats -> StatsFragment()
                R.id.nav_settings -> SettingsFragment()
                else -> HomeFragment()
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragmentContainer, f)
                .commit()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        maybePromptHolidayUpdate()
    }

    /** 新的一年首次打开：如果当年法定节假日数据还没有，询问是否立即联网更新（每年只询问一次） */
    private fun maybePromptHolidayUpdate() {
        val app = application as App
        val year = LocalDate.now().year
        if (!app.prefs.useStatutory) return
        if (app.prefs.holidayPromptYear == year) return
        if (year in app.repo.getHolidayYears()) return
        app.prefs.holidayPromptYear = year
        AlertDialog.Builder(this)
            .setTitle("${year} 年节假日数据尚未更新")
            .setMessage("缺少 ${year} 年法定节假日与调休数据，该年目前只按每周固定工作日判断。\n\n是否现在联网更新？")
            .setNegativeButton("稍后", null)
            .setPositiveButton("立即更新") { _, _ -> runHolidayUpdate(year) }
            .show()
    }

    private fun runHolidayUpdate(year: Int) {
        val app = application as App
        val progress = AlertDialog.Builder(this)
            .setTitle("节假日数据更新")
            .setMessage("正在联网更新 ${year - 1}–${year + 1} 年数据，请稍候…")
            .setCancelable(false)
            .create()
        progress.show()
        val repo = app.repo
        val prefs = app.prefs
        val years = listOf(year - 1, year, year + 1)
        Thread {
            var msg: String
            var updated = false
            try {
                val res = HolidayManager.updateFromNetwork(years, repo, prefs)
                msg = res.summaryText()
                updated = res.hasUpdates
            } catch (e: Exception) {
                msg = "更新失败：${e.message ?: e.javaClass.simpleName}"
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    try { progress.dismiss() } catch (_: Exception) { }
                    return@runOnUiThread
                }
                try { progress.dismiss() } catch (_: Exception) { }
                AlertDialog.Builder(this)
                    .setTitle("节假日数据更新")
                    .setMessage(msg)
                    .setPositiveButton("知道了") { _, _ ->
                        if (updated) refreshCurrentTab()
                    }
                    .setOnCancelListener { if (updated) refreshCurrentTab() }
                    .show()
            }
        }.start()
    }

    private fun refreshCurrentTab() {
        val nav = findViewById<BottomNavigationView>(R.id.bottomNav)
        val f: Fragment = when (nav.selectedItemId) {
            R.id.nav_stats -> StatsFragment()
            R.id.nav_settings -> SettingsFragment()
            else -> HomeFragment()
        }
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, f)
            .commitAllowingStateLoss()
    }

    fun goStats() {
        findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_stats
    }

    fun goHome() {
        findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_home
    }
}