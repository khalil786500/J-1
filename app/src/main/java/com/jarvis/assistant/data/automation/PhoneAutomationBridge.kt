package com.jarvis.assistant.data.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.jarvis.assistant.domain.model.AccessibilityGlobalAction
import com.jarvis.assistant.domain.model.ContactMatch
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.model.InstalledAppInfo
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.model.SystemSettingPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class PhoneAutomationBridge(
    private val context: Context,
    private val errorCenter: ErrorCenter? = null
) {
    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun getLaunchableApps(includeSystemApps: Boolean = true): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val queryIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    queryIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(queryIntent, 0)
            }
            resolved.mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                val pkg = info.activityInfo.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystemApps && isSystem) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                InstalledAppInfo(
                    packageName = pkg,
                    appName = label,
                    isSystemApp = isSystem
                )
            }
                .distinctBy { it.packageName }
                .sortedBy { it.appName.lowercase(Locale.ROOT) }
        }

    suspend fun launchAppByNameOrPackage(query: String): Result<String> {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Specify an app name to launch."))
        }
        val pm = context.packageManager
        val directIntent = pm.getLaunchIntentForPackage(clean)
        if (directIntent != null) {
            return startActivitySafely(directIntent, "Launched $clean.")
        }
        val apps = getLaunchableApps(includeSystemApps = true)
        val normalized = clean.lowercase(Locale.ROOT)
        val match = apps.firstOrNull { it.appName.equals(clean, ignoreCase = true) }
            ?: apps.firstOrNull { it.appName.lowercase(Locale.ROOT).startsWith(normalized) }
            ?: apps.firstOrNull { it.appName.lowercase(Locale.ROOT).contains(normalized) }
            ?: return failAndReport("No launchable app matching '$clean' was found.")

        val launchIntent = pm.getLaunchIntentForPackage(match.packageName)
            ?: return failAndReport("Unable to resolve launcher activity for ${match.appName}.")

        return startActivitySafely(launchIntent, "Opened ${match.appName}.")
    }

    fun openSystemSettings(panel: SystemSettingPanel): Result<String> {
        val intent = when (panel) {
            SystemSettingPanel.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
            SystemSettingPanel.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            SystemSettingPanel.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            SystemSettingPanel.DISPLAY -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            SystemSettingPanel.SOUND -> Intent(Settings.ACTION_SOUND_SETTINGS)
            SystemSettingPanel.BATTERY -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            SystemSettingPanel.APP_NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            SystemSettingPanel.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            SystemSettingPanel.APP_DETAILS -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
        }
        return startActivitySafely(intent, "Opened ${panel.label}.")
    }

    suspend fun searchContacts(query: String): Result<List<ContactMatch>> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) {
            return@withContext Result.failure(
                SecurityException("Contacts permission (READ_CONTACTS) is required to search contacts by name.")
            )
        }
        val clean = query.trim()
        val matches = mutableListOf<ContactMatch>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = if (clean.isNotEmpty()) {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        } else {
            null
        }
        val selectionArgs = if (clean.isNotEmpty()) arrayOf("%$clean%") else null

        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && matches.size < 25) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        matches.add(ContactMatch(id = id, displayName = name, phoneNumber = num))
                    }
                }
            }
            matches.distinctBy { "${it.displayName}:${it.phoneNumber}" }
        }
    }

    suspend fun prepareDialer(recipientOrNumber: String): Result<String> {
        val clean = recipientOrNumber.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Specify a phone number or contact name."))
        }
        val resolvedNumber = resolveNumberOrName(clean)
            ?: return failAndReport(
                if (hasContactsPermission()) {
                    "No contact phone number found matching '$clean'."
                } else {
                    "Grant Contacts permission or speak/enter an exact phone number."
                }
            )
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(resolvedNumber)}"))
        return startActivitySafely(dialIntent, "Prepared phone dialer for $resolvedNumber.")
    }

    suspend fun prepareSms(recipientOrNumber: String, messageBody: String): Result<String> {
        val clean = recipientOrNumber.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Specify a recipient name or phone number."))
        }
        val resolvedNumber = resolveNumberOrName(clean)
            ?: return failAndReport(
                if (hasContactsPermission()) {
                    "No contact phone number found matching '$clean'."
                } else {
                    "Grant Contacts permission or provide an exact phone number."
                }
            )
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(resolvedNumber)}")).apply {
            if (messageBody.isNotBlank()) {
                putExtra("sms_body", messageBody)
            }
        }
        return startActivitySafely(smsIntent, "Prepared SMS draft to $resolvedNumber.")
    }

    fun prepareCalendarEvent(
        title: String,
        description: String = "",
        beginTimeMillis: Long = System.currentTimeMillis() + 3_600_000L,
        endTimeMillis: Long = beginTimeMillis + 3_600_000L
    ): Result<String> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Calendar event title is required."))
        }
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, cleanTitle)
            if (description.isNotBlank()) {
                putExtra(CalendarContract.Events.DESCRIPTION, description)
            }
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginTimeMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endTimeMillis)
        }
        return startActivitySafely(intent, "Opened Calendar composer for '$cleanTitle'.")
    }

    fun performAccessibilityAction(action: AccessibilityGlobalAction): Result<String> {
        val res = JarvisAccessibilityBridgeService.perform(action)
        if (res.isFailure) {
            errorCenter?.report(
                JarvisSystemError.AutomationFailure(
                    userMessage = res.exceptionOrNull()?.message ?: "Accessibility Bridge is disabled.",
                    recoveryAction = "Enable JARVIS Accessibility Bridge in Android Accessibility Settings."
                ),
                surfaceToUser = false
            )
        }
        return res
    }

    private suspend fun resolveNumberOrName(input: String): String? {
        val digitsOnly = input.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 3 && input.none { it.isLetter() }) {
            return digitsOnly
        }
        if (!hasContactsPermission()) return null
        val contacts = searchContacts(input).getOrNull().orEmpty()
        return contacts.firstOrNull()?.phoneNumber
    }

    private fun startActivitySafely(intent: Intent, successMessage: String): Result<String> {
        return try {
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved == null) {
                failAndReport("No Android app installed to handle this action.")
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                Result.success(successMessage)
            }
        } catch (e: Exception) {
            failAndReport(e.message ?: "Android blocked launching target activity.")
        }
    }

    private fun failAndReport(message: String): Result<String> {
        errorCenter?.report(
            JarvisSystemError.AutomationFailure(
                userMessage = message,
                recoveryAction = "Verify the target app or permission and retry."
            ),
            surfaceToUser = false
        )
        return Result.failure(IllegalStateException(message))
    }
}
