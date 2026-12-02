package dev.metzook.teleprompter.asr

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** What the UI shows for one speech model. Settings, onboarding and the prompter read the same flow. */
sealed interface ModelStatus {
    data object Absent : ModelStatus

    /** Queued: no network yet, Wi-Fi only on a metered network, or a retry backing off. */
    data class Waiting(val forWifi: Boolean, val retrying: Boolean) : ModelStatus

    data class Downloading(val progress: DownloadProgress) : ModelStatus

    data object Installed : ModelStatus

    data class Failed(val reason: String) : ModelStatus
}

enum class NetworkKind { NONE, METERED, UNMETERED }

/**
 * App-wide entry point for speech-model downloads: starts and cancels the
 * background work ([ModelDownloadWorker]) and turns WorkManager's state plus
 * the files on disk into one [ModelStatus] flow per model.
 */
class ModelDownloads private constructor(context: Context) {
    private val app = context.applicationContext
    private val work = WorkManager.getInstance(app)
    val manager = ModelManager(File(app.filesDir, "models"))

    // Bumped when files change outside the worker's own state (delete, success).
    private val version = MutableStateFlow(0)

    fun changed() {
        version.value++
    }

    fun status(model: AsrModel): Flow<ModelStatus> =
        combine(work.getWorkInfosForUniqueWorkFlow(workName(model)), version) { infos, _ ->
            statusOf(model, infos.firstOrNull())
        }.flowOn(Dispatchers.IO).distinctUntilChanged()

    fun statuses(models: List<AsrModel>): Flow<Map<String, ModelStatus>> =
        combine(models.map { m -> status(m) }) { all -> models.map { it.id }.zip(all).toMap() }

    private fun statusOf(model: AsrModel, info: WorkInfo?): ModelStatus {
        if (manager.isInstalled(model)) return ModelStatus.Installed
        return when (info?.state) {
            null, WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED -> ModelStatus.Absent
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ModelStatus.Waiting(
                forWifi = TAG_WIFI in info.tags,
                retrying = info.runAttemptCount > 0,
            )
            WorkInfo.State.RUNNING -> {
                val done = info.progress.getLong(ModelDownloadWorker.KEY_DONE, -1)
                val total = info.progress.getLong(ModelDownloadWorker.KEY_TOTAL, model.sizeBytes)
                // Before the first progress push, show what's already on disk.
                val p = if (done >= 0) DownloadProgress(done, total)
                else manager.bytesOnDisk(model).let { DownloadProgress(it, maxOf(it, model.sizeBytes)) }
                ModelStatus.Downloading(p)
            }
            WorkInfo.State.FAILED -> ModelStatus.Failed(
                info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "Download failed",
            )
        }
    }

    /**
     * Queues [model]. [wifiOnly] waits for an unmetered network. A download
     * already queued or running is kept, unless [replace] (to drop a Wi-Fi-only
     * wait and go now, say).
     */
    fun start(model: AsrModel, wifiOnly: Boolean = false, replace: Boolean = false) {
        if (manager.isInstalled(model)) return
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(workDataOf(ModelDownloadWorker.KEY_MODEL to model.id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build(),
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .apply { if (wifiOnly) addTag(TAG_WIFI) }
            .build()
        work.enqueueUniqueWork(
            workName(model),
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun cancel(model: AsrModel) {
        work.cancelUniqueWork(workName(model))
    }

    fun delete(model: AsrModel) {
        cancel(model)
        manager.delete(model)
        changed()
    }

    fun network(): NetworkKind {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return NetworkKind.NONE
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return NetworkKind.NONE)
            ?: return NetworkKind.NONE
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return NetworkKind.NONE
        return if (cm.isActiveNetworkMetered) NetworkKind.METERED else NetworkKind.UNMETERED
    }

    companion object {
        private const val TAG = "model-download"
        private const val TAG_WIFI = "wifi-only"

        private fun workName(model: AsrModel) = "model-download-${model.id}"

        @Volatile
        private var instance: ModelDownloads? = null

        fun get(context: Context): ModelDownloads =
            instance ?: synchronized(this) {
                instance ?: ModelDownloads(context).also { instance = it }
            }
    }
}
