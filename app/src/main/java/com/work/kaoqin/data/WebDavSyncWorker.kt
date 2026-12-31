package com.work.kaoqin.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.work.kaoqin.App
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** WebDAV 自动同步的后台任务：联网时自动生成整机备份并上传到网盘。 */
class WebDavSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val ctx = applicationContext
        val prefs = Prefs(ctx)
        if (prefs.webdavAutoSync == Prefs.WEBDAV_SYNC_OFF) return Result.success()

        val cfg = prefs.webdavConfig()
        val err = cfg.validate()
        if (err != null) {
            prefs.webdavLastAutoSyncError = "尚未配置 WebDAV 网盘"
            return Result.success()
        }

        val repo = (ctx.applicationContext as? App)?.repo ?: Repo(ctx)
        return try {
            val json = BackupManager.buildJson(ctx, repo, prefs)
            val fileName = "kaoqin-backup-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date()) + ".json"
            WebDavClient.upload(cfg, fileName, json.toByteArray(Charsets.UTF_8))
            val now = System.currentTimeMillis()
            prefs.webdavLastBackupAt = now
            prefs.webdavLastBackupName = fileName
            prefs.webdavLastAutoSyncAt = now
            prefs.webdavLastAutoSyncError = ""
            Result.success()
        } catch (e: Exception) {
            prefs.webdavLastAutoSyncError = e.message ?: e.javaClass.simpleName
            Result.retry()
        }
    }
}

object WebDavAutoSync {
    private const val WORK_NAME = "kaoqin_webdav_auto_sync"

    private fun intervalDays(mode: String): Long = when (mode) {
        Prefs.WEBDAV_SYNC_DAY -> 1L
        Prefs.WEBDAV_SYNC_WEEK -> 7L
        Prefs.WEBDAV_SYNC_MONTH -> 30L
        else -> 0L
    }

    private fun buildRequest(days: Long) =
        PeriodicWorkRequestBuilder<WebDavSyncWorker>(days, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

    /** 设置变化时调用：关闭则取消任务，开启则按新周期重新排期。 */
    fun schedule(context: Context, mode: String = Prefs(context).webdavAutoSync) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val days = intervalDays(mode)
        if (days <= 0L) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        wm.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            buildRequest(days)
        )
    }

    /** 应用启动时补登记：已有任务保持不变，避免重置同步周期。 */
    fun ensure(context: Context) {
        val mode = Prefs(context).webdavAutoSync
        val wm = WorkManager.getInstance(context.applicationContext)
        val days = intervalDays(mode)
        if (days <= 0L) return
        wm.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            buildRequest(days)
        )
    }
}
