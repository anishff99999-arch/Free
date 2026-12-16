package com.example.phonecontrol

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.domain.PendingActionConfirmation

data class LaunchableAppInfo(
    val label: String,
    val packageName: String
)

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

sealed interface VoiceActionParseResult {
    data class OpenApp(val appLabel: String, val packageName: String) : VoiceActionParseResult
    data class OpenSettingsScreen(val title: String, val action: String) : VoiceActionParseResult
    data class RequireConfirmation(val confirmation: PendingActionConfirmation) : VoiceActionParseResult
    data class NeedContactsPermission(val contactQuery: String, val isSms: Boolean, val smsBody: String = "") : VoiceActionParseResult
    data object NotADeviceCommand : VoiceActionParseResult
}

class PhoneControlManager(private val context: Context) {
    private val appContext = context.applicationContext

    fun getInstalledLaunchableApps(): List<LaunchableAppInfo> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveList = pm.queryIntentActivities(intent, 0)
        return resolveList.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == appContext.packageName) return@mapNotNull null
            val label = info.loadLabel(pm).toString().trim()
            if (label.isBlank()) return@mapNotNull null
            LaunchableAppInfo(label = label, packageName = pkg)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    fun launchApp(packageName: String): Boolean {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
        return runCatching {
            appContext.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun launchWhatsApp(): Boolean = launchAppOrWeb(
        packageName = "com.whatsapp",
        fallbackUrl = "https://web.whatsapp.com"
    )

    fun launchInstagram(): Boolean = launchAppOrWeb(
        packageName = "com.instagram.android",
        fallbackUrl = "https://www.instagram.com"
    )

    fun launchYouTube(): Boolean = launchAppOrWeb(
        packageName = "com.google.android.youtube",
        fallbackUrl = "https://www.youtube.com"
    )

    fun openGamesCategory(): Boolean {
        val playGames = launchApp("com.google.android.play.games")
        if (playGames) return true
        val installedGames = getInstalledLaunchableApps().firstOrNull { app ->
            val l = app.label.lowercase()
            "game" in l || "bgmi" in l || "pubg" in l || "free fire" in l || "chess" in l || "ludo" in l
        }
        if (installedGames != null) {
            return launchApp(installedGames.packageName)
        }
        return openUrl("https://play.google.com/store/apps/category/GAME")
    }

    fun openUrl(url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openSystemSettings(action: String = Settings.ACTION_SETTINGS): Boolean {
        return runCatching {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun searchContacts(query: String): List<ContactMatch> {
        if (!hasContactsPermission() || query.isBlank()) return emptyList()
        val results = mutableListOf<ContactMatch>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%${query.trim()}%")
        runCatching {
            appContext.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < 10) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    if (name.isNotBlank() && num.isNotBlank()) {
                        results.add(ContactMatch(name, num))
                    }
                }
            }
        }
        return results.distinctBy { it.phoneNumber.replace(" ", "") }
    }

    fun executeConfirmedDial(phoneNumber: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phoneNumber)}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun executeConfirmedSms(phoneNumber: String, body: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(phoneNumber)}"))
                .putExtra("sms_body", body)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun tryParseDeviceCommand(rawInput: String): VoiceActionParseResult {
        val text = rawInput.trim()
        val lower = text.lowercase()

        // 1. Settings shortcuts
        when {
            lower in listOf("open settings", "settings kholo", "phone settings") ->
                return VoiceActionParseResult.OpenSettingsScreen("Phone Settings", Settings.ACTION_SETTINGS)
            "wifi settings" in lower || "wi-fi settings" in lower ->
                return VoiceActionParseResult.OpenSettingsScreen("Wi-Fi Settings", Settings.ACTION_WIFI_SETTINGS)
            "bluetooth settings" in lower ->
                return VoiceActionParseResult.OpenSettingsScreen("Bluetooth Settings", Settings.ACTION_BLUETOOTH_SETTINGS)
        }

        // 2. Quick app launch commands (English + Hinglish)
        val openMatch = Regex("^(?:open|launch|start|kholo)\\s+(.+)$", RegexOption.IGNORE_CASE).find(lower)
            ?: Regex("^(.+?)\\s+(?:kholo|open karo|chalu karo)$", RegexOption.IGNORE_CASE).find(lower)

        if (openMatch != null) {
            val target = openMatch.groupValues[1].trim()
            when {
                "whatsapp" in target -> return VoiceActionParseResult.OpenApp("WhatsApp", "com.whatsapp")
                "instagram" in target || "insta" == target -> return VoiceActionParseResult.OpenApp("Instagram", "com.instagram.android")
                "youtube" in target -> return VoiceActionParseResult.OpenApp("YouTube", "com.google.android.youtube")
                else -> {
                    val matched = getInstalledLaunchableApps().firstOrNull {
                        it.label.lowercase() == target || target in it.label.lowercase()
                    }
                    if (matched != null) {
                        return VoiceActionParseResult.OpenApp(matched.label, matched.packageName)
                    }
                }
            }
        }

        // 3. Call preparation with confirmation
        val callMatch = Regex("^(?:call|dial|phone karo)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (callMatch != null) {
            val target = callMatch.groupValues[1].trim()
            val digitsOnly = target.filter { it.isDigit() || it == '+' }
            if (digitsOnly.length >= 3 && digitsOnly.length >= target.length / 2) {
                return VoiceActionParseResult.RequireConfirmation(
                    PendingActionConfirmation.CallNumber(displayName = target, phoneNumber = digitsOnly)
                )
            }
            if (!hasContactsPermission()) {
                return VoiceActionParseResult.NeedContactsPermission(contactQuery = target, isSms = false)
            }
            val contact = searchContacts(target).firstOrNull()
            if (contact != null) {
                return VoiceActionParseResult.RequireConfirmation(
                    PendingActionConfirmation.CallNumber(contact.displayName, contact.phoneNumber)
                )
            }
        }

        // 4. SMS preparation with confirmation: "sms Rahul hello there"
        val smsMatch = Regex("^(?:sms|text message)\\s+(\\S+)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
        if (smsMatch != null) {
            val target = smsMatch.groupValues[1].trim()
            val msgBody = smsMatch.groupValues[2].trim()
            val digitsOnly = target.filter { it.isDigit() || it == '+' }
            if (digitsOnly.length >= 3 && digitsOnly.length >= target.length / 2) {
                return VoiceActionParseResult.RequireConfirmation(
                    PendingActionConfirmation.PrepareSms(target, digitsOnly, msgBody)
                )
            }
            if (!hasContactsPermission()) {
                return VoiceActionParseResult.NeedContactsPermission(target, isSms = true, smsBody = msgBody)
            }
            val contact = searchContacts(target).firstOrNull()
            if (contact != null) {
                return VoiceActionParseResult.RequireConfirmation(
                    PendingActionConfirmation.PrepareSms(contact.displayName, contact.phoneNumber, msgBody)
                )
            }
        }

        return VoiceActionParseResult.NotADeviceCommand
    }

    private fun launchAppOrWeb(packageName: String, fallbackUrl: String): Boolean {
        return launchApp(packageName) || openUrl(fallbackUrl)
    }
}
