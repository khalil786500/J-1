package com.jarvis.assistant.data.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.jarvis.assistant.JarvisApplication
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.domain.model.BackgroundWorkStatus
import com.jarvis.assistant.domain.model.BackgroundWorkType
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.WakeWordServiceState

class ReminderReconciliationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? JarvisApplication ?: return Result.failure()
        val container = app.container
        container.backgroundWorkRepository.updateWorkStatus(
            type = BackgroundWorkType.REMINDER_RECONCILIATION,
            status = BackgroundWorkStatus.RUNNING,
            summary = "Reconciling scheduled reminders..."
        )
        return try {
            val now = System.currentTimeMillis()
            val prefs = container.preferencesRepository.getCurrentPreferences()
            val scheduled = container.reminderRepository.getScheduledRemindersSnapshot()
            var triggered = 0
            var rescheduled = 0

            scheduled.forEach { reminder ->
                if (reminder.triggerAtMillis <= now) {
                    if (reminder.repeatInterval == ReminderRepeat.ONCE) {
                        container.notificationHelper.notifyReminderDue(
                            preferences = prefs,
                            reminderId = reminder.id,
                            title = reminder.title,
                            notes = reminder.notes.ifBlank { "Scheduled reminder reconciled" }
                        )
                        container.reminderRepository.markTriggered(reminder.id, null)
                        triggered++
                    } else {
                        val next = ReminderScheduler.computeNextTriggerMillis(
                            currentTriggerMillis = reminder.triggerAtMillis,
                            repeatInterval = reminder.repeatInterval,
                            timeZoneId = reminder.timeZoneId,
                            nowMillis = now
                        )
                        if (next != null) {
                            val updated = reminder.copy(triggerAtMillis = next)
                            val mode = container.reminderScheduler.schedule(updated)
                            container.reminderRepository.updateReminder(updated.copy(executionMode = mode))
                            rescheduled++
                        }
                    }
                } else {
                    val mode = container.reminderScheduler.schedule(reminder)
                    if (mode != reminder.executionMode) {
                        container.reminderRepository.updateReminder(reminder.copy(executionMode = mode))
                    }
                    rescheduled++
                }
            }

            container.backgroundWorkRepository.updateWorkStatus(
                type = BackgroundWorkType.REMINDER_RECONCILIATION,
                status = BackgroundWorkStatus.SUCCEEDED,
                summary = "Checked ${scheduled.size} scheduled reminders ($triggered due, $rescheduled active).",
                nextAttemptHint = "Periodic 6h cadence",
                incrementRunCount = true
            )
            Result.success()
        } catch (e: Exception) {
            container.backgroundWorkRepository.updateWorkStatus(
                type = BackgroundWorkType.REMINDER_RECONCILIATION,
                status = BackgroundWorkStatus.RETRY_SCHEDULED,
                summary = e.message ?: "Reminder reconciliation deferred.",
                nextAttemptHint = "Exponential backoff retry"
            )
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}

class MemoryMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? JarvisApplication ?: return Result.failure()
        val container = app.container
        container.backgroundWorkRepository.updateWorkStatus(
            type = BackgroundWorkType.MEMORY_MAINTENANCE,
            status = BackgroundWorkStatus.RUNNING,
            summary = "Scanning personal memory index..."
        )
        return try {
            val snapshot = container.memoryRepository.getAllMemorySnapshot()
            val prefs = container.preferencesRepository.getCurrentPreferences()
            container.backgroundWorkRepository.updateWorkStatus(
                type = BackgroundWorkType.MEMORY_MAINTENANCE,
                status = BackgroundWorkStatus.SUCCEEDED,
                summary = "Verified ${snapshot.size} memory items (memory=${if (prefs.memoryEnabled) "enabled" else "paused"}).",
                nextAttemptHint = "Periodic 24h cadence",
                incrementRunCount = true
            )
            Result.success()
        } catch (e: Exception) {
            container.backgroundWorkRepository.updateWorkStatus(
                type = BackgroundWorkType.MEMORY_MAINTENANCE,
                status = BackgroundWorkStatus.FAILED,
                summary = e.message ?: "Memory maintenance failed."
            )
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

class WakeWordRecoveryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? JarvisApplication ?: return Result.failure()
        val container = app.container
        container.backgroundWorkRepository.updateWorkStatus(
            type = BackgroundWorkType.WAKE_WORD_RECOVERY,
            status = BackgroundWorkStatus.RUNNING,
            summary = "Checking Wake Word Foreground Service eligibility..."
        )
        return try {
            val prefs = container.preferencesRepository.getCurrentPreferences()
            val runtimeState = container.wakeWordServiceController.runtimeSnapshot.value.serviceState
            val needsPrompt = prefs.wakeWordEnabled &&
                prefs.backgroundListeningEnabled &&
                runtimeState == WakeWordServiceState.STOPPED

            if (needsPrompt) {
                // Android 14+ restricts starting microphone FGS from background; notify safely to let user tap-to-resume.
                container.notificationHelper.notifyWakeWordRecoveryPrompt(prefs, prefs.wakePhrase)
            }
            val msg = when {
                !prefs.wakeWordEnabled -> "Wake word preference is disabled."
                runtimeState == WakeWordServiceState.LISTENING -> "Wake Word Foreground Service is active."
                needsPrompt -> "Posted tap-to-resume notification (respects Android 14+ microphone FGS policy)."
                else -> "Wake Word standby verified."
            }
            container.backgroundWorkRepository.updateWorkStatus(
                type = BackgroundWorkType.WAKE_WORD_RECOVERY,
                status = BackgroundWorkStatus.SUCCEEDED,
                summary = msg,
                nextAttemptHint = "Periodic 12h cadence",
                incrementRunCount = true
            )
            Result.success()
        } catch (e: Exception) {
            container.backgroundWorkRepository.updateWorkStatus(
                type = BackgroundWorkType.WAKE_WORD_RECOVERY,
                status = BackgroundWorkStatus.FAILED,
                summary = e.message ?: "Wake recovery check failed."
            )
            Result.failure()
        }
    }
}
