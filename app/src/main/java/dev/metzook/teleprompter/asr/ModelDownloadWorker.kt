package dev.metzook.teleprompter.asr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.metzook.teleprompter.settings.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Downloads one speech model in the background (WorkManager, expedited and
 * promoted to a foreground service with a progress notification), so leaving
 * the screen that started it doesn't cancel it. [ModelManager] resumes the
 * partial files on every attempt, so a retry, a lost network or a process
 * death costs only the bytes in flight. State reaches the UI through
 * WorkManager's progress data, read by [ModelDownloads].
 */
class ModelDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    private val model: AsrModel? = AsrModels.byIdOrNull(inputData.getString(KEY_MODEL))

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(model ?: AsrModels.EN_KROKO, DownloadProgress(0, 0))

    override suspend fun doWork(): Result {
        val model = model ?: return Result.failure(workDataOf(KEY_ERROR to "Unknown model"))
        val manager = ModelDownloads.get(applicationContext).manager
        if (manager.isInstalled(model)) return Result.success()

        // Foreground while the app is visible keeps the download alive after it
        // isn't. Refused from the background on Android 12+; the work then runs
        // as a plain job, and resume covers it if the system stops it.
        runCatching { setForeground(foregroundInfo(model, DownloadProgress(0, model.sizeBytes))) }

        var lastPush = 0L
        try {
            manager.download(model) { p ->
                val now = SystemClock.elapsedRealtime()
                if (now - lastPush >= PROGRESS_INTERVAL_MS || p.done >= p.total) {
                    lastPush = now
                    setProgressAsync(workDataOf(KEY_DONE to p.done, KEY_TOTAL to p.total))
                    notify(model, p)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            dismiss(model)
            val retryable = (e as? DownloadFailure)?.retryable ?: true
            return if (retryable && runAttemptCount < MAX_ATTEMPTS - 1) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Download failed")))
            }
        }

        // The default model is the fallback for scripts of no detectable
        // language: point it at this one unless it already names an installed model.
        val settings = SettingsRepository(applicationContext)
        if (!manager.isInstalled(AsrModels.byId(settings.settings.first().asrModelId))) {
            settings.setAsrModelId(model.id)
        }
        ModelDownloads.get(applicationContext).changed()
        dismiss(model)
        return Result.success()
    }

    /** A notification posted outside the foreground service would stay "ongoing". */
    private fun dismiss(model: AsrModel) {
        NotificationManagerCompat.from(applicationContext).cancel(notificationId(model))
    }

    private fun notify(model: AsrModel, p: DownloadProgress) {
        val nm = NotificationManagerCompat.from(applicationContext)
        if (!nm.areNotificationsEnabled()) return
        try {
            nm.notify(notificationId(model), notification(model, p))
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS refused: progress still shows in the app.
        }
    }

    private fun foregroundInfo(model: AsrModel, p: DownloadProgress) = ForegroundInfo(
        notificationId(model),
        notification(model, p),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    private fun notification(model: AsrModel, p: DownloadProgress): Notification {
        ensureChannel(applicationContext)
        val cancel = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val pct = (p.fraction * 100).toInt()
        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("${model.languageName} speech model")
            .setContentText(if (p.total > 0) "${mb(p.done)} of ${mb(p.total)}" else null)
            .setProgress(100, pct, p.total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    companion object {
        const val KEY_MODEL = "model"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        private const val CHANNEL_ID = "model-downloads"
        private const val NOTIFICATION_BASE = 4200
        private const val PROGRESS_INTERVAL_MS = 400L
        private const val MAX_ATTEMPTS = 5

        private fun notificationId(model: AsrModel) =
            NOTIFICATION_BASE + Math.floorMod(model.id.hashCode(), 1000)

        /** "71 MB", with a no-break space so the unit never wraps alone. */
        fun mb(bytes: Long): String = "${(bytes + 500_000) / 1_000_000} MB"

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW),
                )
            }
        }
    }
}
