package com.jarvis.assistant.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.JarvisPreferences

class NotificationHelper(private val context: Context) {

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun notifyAiResponseIfAllowed(
        preferences: JarvisPreferences,
        assistantName: String,
        previewText: String
    ) {
        if (!preferences.notificationsEnabled || !preferences.notifyOnAiResponse) return
        if (!hasNotificationPermission()) return

        ensureChannels(preferences)
        val notification = NotificationCompat.Builder(context, AI_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$assistantName responded")
            .setContentText(previewText.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(previewText.take(400)))
            .setContentIntent(createLaunchPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply {
                if (!preferences.notificationSound) setSilent(true)
            }
            .build()

        postSafely(RESPONSE_NOTIFICATION_ID, notification)
    }

    fun notifyErrorIfAllowed(
        preferences: JarvisPreferences,
        errorText: String
    ) {
        if (!preferences.notificationsEnabled || !preferences.notifyOnErrors) return
        if (!hasNotificationPermission()) return

        ensureChannels(preferences)
        val notification = NotificationCompat.Builder(context, AI_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("JARVIS Link Fault")
            .setContentText(errorText.take(140))
            .setContentIntent(createLaunchPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply {
                if (!preferences.notificationSound) setSilent(true)
            }
            .build()

        postSafely(ERROR_NOTIFICATION_ID, notification)
    }

    fun notifyReminderDue(
        preferences: JarvisPreferences,
        reminderId: String,
        title: String,
        notes: String
    ) {
        if (!preferences.notificationsEnabled && !preferences.notifyOnTasksAndReminders) return
        if (!hasNotificationPermission()) return

        ensureChannels(preferences)
        val body = notes.ifBlank { "Scheduled reminder from ${preferences.assistantName}" }
        val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.take(80))
            .setContentText(body.take(140))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(350)))
            .setContentIntent(createLaunchPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply {
                if (!preferences.notificationSound) setSilent(true)
            }
            .build()

        val id = REMINDER_BASE_NOTIFICATION_ID + (reminderId.hashCode() and 0x0FFF)
        postSafely(id, notification)
    }

    fun notifyAiTaskCompleteIfAllowed(
        preferences: JarvisPreferences,
        taskTitle: String,
        detail: String
    ) {
        if (!preferences.notificationsEnabled || !preferences.notifyOnBackgroundTasks) return
        if (!hasNotificationPermission()) return

        ensureChannels(preferences)
        val notification = NotificationCompat.Builder(context, TASKS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(taskTitle.take(80))
            .setContentText(detail.take(140))
            .setContentIntent(createLaunchPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply {
                if (!preferences.notificationSound) setSilent(true)
            }
            .build()

        postSafely(TASK_COMPLETE_NOTIFICATION_ID, notification)
    }

    fun notifySecurityAlert(
        preferences: JarvisPreferences,
        title: String,
        body: String
    ) {
        if (!preferences.notifyOnSecurityEvents) return
        if (!hasNotificationPermission()) return

        ensureChannels(preferences)
        val notification = NotificationCompat.Builder(context, SECURITY_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.take(80))
            .setContentText(body.take(160))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(350)))
            .setContentIntent(createLaunchPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        postSafely(SECURITY_ALERT_NOTIFICATION_ID, notification)
    }

    fun notifyWakeWordRecoveryPrompt(
        preferences: JarvisPreferences,
        wakePhrase: String
    ) {
        if (!preferences.wakeWordServiceAutoPrompt || !preferences.notifyOnWakeWordService) return
        if (!hasNotificationPermission()) return

        ensureChannels(preferences)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_RESUME_WAKE_LISTENING
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            71,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, SERVICE_STATUS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Resume JARVIS Wake Listening")
            .setContentText("Tap to reactivate '$wakePhrase' foreground microphone listener after restart.")
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        postSafely(WAKE_RECOVERY_NOTIFICATION_ID, notification)
    }

    fun buildWakeWordForegroundNotification(
        wakePhrase: String,
        isPaused: Boolean,
        statusDetail: String
    ): android.app.Notification {
        ensureChannels(JarvisPreferences())
        val toggleAction = if (isPaused) ACTION_SERVICE_RESUME else ACTION_SERVICE_PAUSE
        val toggleLabel = if (isPaused) "Resume" else "Pause"

        val toggleIntent = Intent(context, Class.forName("com.jarvis.assistant.voice.WakeWordForegroundService")).apply {
            action = toggleAction
        }
        val togglePi = PendingIntent.getService(
            context,
            81,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, Class.forName("com.jarvis.assistant.voice.WakeWordForegroundService")).apply {
            action = ACTION_SERVICE_STOP
        }
        val stopPi = PendingIntent.getService(
            context,
            82,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isPaused) {
            "JARVIS Wake Listener Paused"
        } else {
            context.getString(R.string.wake_word_notification_title)
        }
        val text = if (statusDetail.isNotBlank()) {
            statusDetail
        } else {
            context.getString(R.string.wake_word_notification_text, wakePhrase)
        }

        return NotificationCompat.Builder(context, WAKE_WORD_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(createLaunchPendingIntent())
            .addAction(0, toggleLabel, togglePi)
            .addAction(0, "Stop", stopPi)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createLaunchPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postSafely(notificationId: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; ignore safely
        }
    }

    fun ensureChannels(preferences: JarvisPreferences) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val aiImportance = if (preferences.notificationSound) {
            NotificationManager.IMPORTANCE_DEFAULT
        } else {
            NotificationManager.IMPORTANCE_LOW
        }
        val reminderImportance = if (preferences.notificationSound) {
            NotificationManager.IMPORTANCE_HIGH
        } else {
            NotificationManager.IMPORTANCE_DEFAULT
        }

        val channels = listOf(
            NotificationChannel(
                AI_CHANNEL_ID,
                "JARVIS Assistant Alerts",
                aiImportance
            ).apply {
                description = "Notifications for Gemini responses and link errors"
                enableVibration(preferences.notificationVibration)
            },
            NotificationChannel(
                REMINDER_CHANNEL_ID,
                "JARVIS Reminders & Tasks",
                reminderImportance
            ).apply {
                description = "Scheduled reminders and due task alerts"
                enableVibration(preferences.notificationVibration)
            },
            NotificationChannel(
                TASKS_CHANNEL_ID,
                "JARVIS Summaries & Automation",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications for completed AI summaries, workflows, and document analyses"
                enableVibration(preferences.notificationVibration)
            },
            NotificationChannel(
                WAKE_WORD_CHANNEL_ID,
                "JARVIS Wake Word Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent indicator while foreground microphone wake listener is running"
                setShowBadge(false)
            },
            NotificationChannel(
                SERVICE_STATUS_CHANNEL_ID,
                "JARVIS Service Recovery",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Tap-to-resume prompts for background services after device restart"
            },
            NotificationChannel(
                SECURITY_CHANNEL_ID,
                "JARVIS Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "PIN lockouts, unauthorized attempts, and key vault notifications"
                enableVibration(true)
            }
        )
        manager.createNotificationChannels(channels)
    }

    companion object {
        const val AI_CHANNEL_ID = "jarvis_assistant_channel_v1"
        const val REMINDER_CHANNEL_ID = "jarvis_reminders_channel_v1"
        const val TASKS_CHANNEL_ID = "jarvis_tasks_channel_v1"
        const val WAKE_WORD_CHANNEL_ID = "jarvis_wake_word_service_channel_v1"
        const val SERVICE_STATUS_CHANNEL_ID = "jarvis_service_status_channel_v1"
        const val SECURITY_CHANNEL_ID = "jarvis_security_alerts_channel_v1"

        const val ACTION_SERVICE_PAUSE = "com.jarvis.assistant.action.WAKE_PAUSE"
        const val ACTION_SERVICE_RESUME = "com.jarvis.assistant.action.WAKE_RESUME"
        const val ACTION_SERVICE_STOP = "com.jarvis.assistant.action.WAKE_STOP"
        const val ACTION_RESUME_WAKE_LISTENING = "com.jarvis.assistant.action.RESUME_WAKE_LISTENING"
        const val ACTION_OPEN_VOICE_COMMAND = "com.jarvis.assistant.action.OPEN_VOICE_COMMAND"
        const val EXTRA_WAKE_TRANSCRIPT = "extra_wake_transcript"

        const val WAKE_FOREGROUND_NOTIFICATION_ID = 3001
        private const val RESPONSE_NOTIFICATION_ID = 1001
        private const val ERROR_NOTIFICATION_ID = 1002
        private const val TASK_COMPLETE_NOTIFICATION_ID = 1003
        private const val WAKE_RECOVERY_NOTIFICATION_ID = 3002
        private const val SECURITY_ALERT_NOTIFICATION_ID = 4001
        private const val REMINDER_BASE_NOTIFICATION_ID = 2000
    }
}
