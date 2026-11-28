package com.jarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class VoiceCapabilityReport(
    val hasMicrophoneHardware: Boolean,
    val hasRecordAudioPermission: Boolean,
    val hasNotificationPermission: Boolean,
    val isSpeechRecognitionAvailable: Boolean,
    val isOnDeviceRecognitionAvailable: Boolean
)

class VoicePermissionManager(private val context: Context) {

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun isOnDeviceRecognitionAvailable(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            false
        }

    fun hasMicrophoneHardware(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    fun getCapabilityReport(): VoiceCapabilityReport = VoiceCapabilityReport(
        hasMicrophoneHardware = hasMicrophoneHardware(),
        hasRecordAudioPermission = hasRecordAudioPermission(),
        hasNotificationPermission = hasNotificationPermission(),
        isSpeechRecognitionAvailable = isSpeechRecognitionAvailable(),
        isOnDeviceRecognitionAvailable = isOnDeviceRecognitionAvailable()
    )

    fun createAppSettingsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
