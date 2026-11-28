package com.jarvis.assistant.data.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.JarvisApplication
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.domain.model.ReminderRepeat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_TIME_CHANGED
        ) {
            return
        }

        val app = context.applicationContext as? JarvisApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                val scheduled = container.reminderRepository.getScheduledRemindersSnapshot()
                val prefs = container.preferencesRepository.getCurrentPreferences()

                scheduled.forEach { reminder ->
                    if (reminder.triggerAtMillis <= now) {
                        if (reminder.repeatInterval == ReminderRepeat.ONCE) {
                            container.notificationHelper.notifyReminderDue(
                                preferences = prefs,
                                reminderId = reminder.id,
                                title = reminder.title,
                                notes = reminder.notes.ifBlank { "Missed while device was off" }
                            )
                            container.reminderRepository.markTriggered(reminder.id, null)
                        } else {
                            val next = ReminderScheduler.computeNextTriggerMillis(
                                currentTriggerMillis = reminder.triggerAtMillis,
                                repeatInterval = reminder.repeatInterval,
                                timeZoneId = reminder.timeZoneId,
                                nowMillis = now
                            )
                            if (next != null) {
                                val nextReminder = reminder.copy(triggerAtMillis = next)
                                val mode = container.reminderScheduler.schedule(nextReminder)
                                container.reminderRepository.updateReminder(
                                    nextReminder.copy(executionMode = mode)
                                )
                            }
                        }
                    } else {
                        val mode = container.reminderScheduler.schedule(reminder)
                        if (mode != reminder.executionMode) {
                            container.reminderRepository.updateReminder(
                                reminder.copy(executionMode = mode)
                            )
                        }
                    }
                }

                // Episode 5: Re-ensure WorkManager periodic tasks and post safe tap-to-resume wake prompt (no background mic FGS start).
                container.backgroundWorkManager.ensurePeriodicWorkersScheduled(prefs.backgroundWorkersEnabled)
                if (prefs.wakeWordEnabled && prefs.backgroundListeningEnabled && prefs.wakeWordServiceAutoPrompt) {
                    container.notificationHelper.notifyWakeWordRecoveryPrompt(prefs, prefs.wakePhrase)
                }
            } catch (_: Exception) {
                // Direct-boot or storage unavailable before user unlock; ignore safely
            } finally {
                pendingResult.finish()
            }
        }
    }
}
