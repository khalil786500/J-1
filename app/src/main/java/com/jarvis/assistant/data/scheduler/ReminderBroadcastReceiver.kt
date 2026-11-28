package com.jarvis.assistant.data.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.JarvisApplication
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ReminderStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ReminderScheduler.ACTION_TRIGGER_REMINDER) return
        val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID) ?: return
        val app = context.applicationContext as? JarvisApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val reminder = container.reminderRepository.getReminderById(reminderId)
                if (reminder != null && reminder.status == ReminderStatus.SCHEDULED) {
                    val prefs = container.preferencesRepository.getCurrentPreferences()
                    container.notificationHelper.notifyReminderDue(
                        preferences = prefs,
                        reminderId = reminder.id,
                        title = reminder.title,
                        notes = reminder.notes
                    )

                    val nextTrigger = ReminderScheduler.computeNextTriggerMillis(
                        currentTriggerMillis = reminder.triggerAtMillis,
                        repeatInterval = reminder.repeatInterval,
                        timeZoneId = reminder.timeZoneId
                    )

                    if (nextTrigger != null && reminder.repeatInterval != ReminderRepeat.ONCE) {
                        val updatedMode = container.reminderScheduler.schedule(
                            reminder.copy(triggerAtMillis = nextTrigger)
                        )
                        container.reminderRepository.markTriggered(reminder.id, nextTrigger)
                        container.reminderRepository.updateReminder(
                            reminder.copy(
                                triggerAtMillis = nextTrigger,
                                executionMode = updatedMode,
                                status = ReminderStatus.SCHEDULED
                            )
                        )
                    } else {
                        container.reminderRepository.markTriggered(reminder.id, null)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
