package com.jarvis.assistant.data.background

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.jarvis.assistant.domain.model.BackgroundWorkRecord
import com.jarvis.assistant.domain.model.BackgroundWorkStatus
import com.jarvis.assistant.domain.model.BackgroundWorkType
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.repository.BackgroundWorkRepository
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class BackgroundWorkManager(
    private val context: Context,
    private val repository: BackgroundWorkRepository,
    private val errorCenter: ErrorCenter
) {
    val workRecords: Flow<List<BackgroundWorkRecord>> = repository.observeWorkRecords()

    fun ensurePeriodicWorkersScheduled(enabled: Boolean) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrElse { err ->
            errorCenter.report(
                JarvisSystemError.BackgroundWorkFailure(
                    userMessage = "Unable to access Android WorkManager.",
                    recoveryAction = "Restart the application.",
                    technicalCause = err::class.java.simpleName
                ),
                surfaceToUser = false
            )
            return
        }

        if (!enabled) {
            BackgroundWorkType.entries.forEach { wm.cancelUniqueWork(it.uniqueName) }
            return
        }

        val batteryFriendlyConstraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val reminderReq = PeriodicWorkRequestBuilder<ReminderReconciliationWorker>(6, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            BackgroundWorkType.REMINDER_RECONCILIATION.uniqueName,
            ExistingPeriodicWorkPolicy.KEEP,
            reminderReq
        )

        val memoryReq = PeriodicWorkRequestBuilder<MemoryMaintenanceWorker>(24, TimeUnit.HOURS)
            .setConstraints(batteryFriendlyConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            BackgroundWorkType.MEMORY_MAINTENANCE.uniqueName,
            ExistingPeriodicWorkPolicy.KEEP,
            memoryReq
        )

        val wakeReq = PeriodicWorkRequestBuilder<WakeWordRecoveryWorker>(12, TimeUnit.HOURS)
            .setConstraints(batteryFriendlyConstraints)
            .build()
        wm.enqueueUniquePeriodicWork(
            BackgroundWorkType.WAKE_WORD_RECOVERY.uniqueName,
            ExistingPeriodicWorkPolicy.KEEP,
            wakeReq
        )
    }

    suspend fun runNow(type: BackgroundWorkType) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        repository.updateWorkStatus(
            type = type,
            status = BackgroundWorkStatus.RUNNING,
            summary = "Queued immediate background run...",
            nextAttemptHint = "Running shortly"
        )
        val request = when (type) {
            BackgroundWorkType.REMINDER_RECONCILIATION ->
                OneTimeWorkRequestBuilder<ReminderReconciliationWorker>()
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
            BackgroundWorkType.MEMORY_MAINTENANCE ->
                OneTimeWorkRequestBuilder<MemoryMaintenanceWorker>()
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
            BackgroundWorkType.WAKE_WORD_RECOVERY ->
                OneTimeWorkRequestBuilder<WakeWordRecoveryWorker>().build()
        }
        wm.enqueueUniqueWork(
            "${type.uniqueName}_immediate",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    suspend fun cancelWorker(type: BackgroundWorkType) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull()
        wm?.cancelUniqueWork(type.uniqueName)
        wm?.cancelUniqueWork("${type.uniqueName}_immediate")
        repository.updateWorkStatus(
            type = type,
            status = BackgroundWorkStatus.CANCELLED,
            summary = "Cancelled by user.",
            nextAttemptHint = "Manual restart required"
        )
    }
}
