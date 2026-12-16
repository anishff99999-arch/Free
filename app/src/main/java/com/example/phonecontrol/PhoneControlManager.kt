package com.example.phonecontrol

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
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
    data object OpenGames : VoiceActionParseResult
    data object OpenCamera : VoiceActionParseResult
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

    fun launchAppSmart(packageName: String): Boolean {
        return when (packageName) {
            "com.whatsapp" -> launchWhatsApp()
            "com.instagram.android" -> launchInstagram()
            "com.google.android.youtube" -> launchYouTube()
            else -> launchApp(packageName)
        }
    }

    fun launchWhatsApp(): Boolean {
        if (launchApp("com.whatsapp") || launchApp("com.whatsapp.w4b")) return true
        val matched = getInstalledLaunchableApps().firstOrNull { "whatsapp" in it.label.lowercase() }
        if (matched != null && launchApp(matched.packageName)) return true
        return openUrl("https://web.whatsapp.com")
    }

    fun launchInstagram(): Boolean {
        if (launchApp("com.instagram.android") || launchApp("com.instagram.lite")) return true
        val matched = getInstalledLaunchableApps().firstOrNull { "instagram" in it.label.lowercase() }
        if (matched != null && launchApp(matched.packageName)) return true
        return openUrl("https://www.instagram.com")
    }

    fun launchYouTube(): Boolean {
        if (launchApp("com.google.android.youtube")) return true
        val matched = getInstalledLaunchableApps().firstOrNull {
            "youtube" in it.label.lowercase() && "music" !in it.label.lowercase()
        } ?: getInstalledLaunchableApps().firstOrNull { "youtube" in it.label.lowercase() }
        if (matched != null && launchApp(matched.packageName)) return true
        return openUrl("vnd.youtube://") || openUrl("https://m.youtube.com")
    }

    fun launchCamera(): Boolean {
        val installedCamera = getInstalledLaunchableApps().firstOrNull { app ->
            val l = app.label.lowercase()
            val p = app.packageName.lowercase()
            "camera" in l || ".camera" in p
        }
        if (installedCamera != null && launchApp(installedCamera.packageName)) {
            return true
        }
        return runCatching {
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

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

        // 1. Settings shortcuts (English, Hinglish, and Hindi Devanagari)
        if (containsAny(lower, "setting", "सेटिंग", "सेटिंग्स")) {
            return when {
                containsAny(lower, "wifi", "wi-fi", "वाईफाई", "वाई-फाई") ->
                    VoiceActionParseResult.OpenSettingsScreen("Wi-Fi Settings", Settings.ACTION_WIFI_SETTINGS)
                containsAny(lower, "bluetooth", "ब्लूटूथ") ->
                    VoiceActionParseResult.OpenSettingsScreen("Bluetooth Settings", Settings.ACTION_BLUETOOTH_SETTINGS)
                containsAny(lower, "display", "brightness", "डिस्प्ले", "स्क्रीन") ->
                    VoiceActionParseResult.OpenSettingsScreen("Display Settings", Settings.ACTION_DISPLAY_SETTINGS)
                containsAny(lower, "battery", "बैटरी") ->
                    VoiceActionParseResult.OpenSettingsScreen("Battery Settings", Settings.ACTION_BATTERY_SAVER_SETTINGS)
                containsAny(lower, "sound", "volume", "साउंड", "आवाज़") ->
                    VoiceActionParseResult.OpenSettingsScreen("Sound Settings", Settings.ACTION_SOUND_SETTINGS)
                containsAny(lower, "location", "gps", "लोकेशन") ->
                    VoiceActionParseResult.OpenSettingsScreen("Location Settings", Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                else ->
                    VoiceActionParseResult.OpenSettingsScreen("Phone Settings", Settings.ACTION_SETTINGS)
            }
        }
        if (containsAny(lower, "wifi settings", "wi-fi settings", "वाईफाई सेटिंग")) {
            return VoiceActionParseResult.OpenSettingsScreen("Wi-Fi Settings", Settings.ACTION_WIFI_SETTINGS)
        }
        if (containsAny(lower, "bluetooth settings", "ब्लूटूथ सेटिंग")) {
            return VoiceActionParseResult.OpenSettingsScreen("Bluetooth Settings", Settings.ACTION_BLUETOOTH_SETTINGS)
        }

        // 2. App Launch Commands (English + Hinglish + Hindi Devanagari)
        val hasOpenIntent = containsAny(
            lower,
            "open", "launch", "start", "run", "play", "kholo", "khol do", "khol", "kholna",
            "chalao", "chala do", "chala", "chalu", "lagao", "dikhao", "on karo",
            "खोलो", "खोल दो", "खोलिए", "खोलें", "खोल", "चलाओ", "चला दो", "चलाएं", "चला",
            "शुरू करो", "लगाओ", "दिखाओ", "ऑन करो", "ओपन"
        )
        if (hasOpenIntent) {
            val cleanedTarget = extractAppTarget(lower)
            if (cleanedTarget.isNotBlank()) {
                resolveKnownAppOrInstalled(cleanedTarget)?.let { return it }
            }
        }

        // 3. Call preparation with confirmation (English + Hinglish + Hindi Devanagari)
        val callTarget = extractCallTarget(text)
        if (callTarget != null) {
            val digitsOnly = callTarget.filter { it.isDigit() || it == '+' }
            if (digitsOnly.length >= 3 && digitsOnly.length >= callTarget.length / 2) {
                return VoiceActionParseResult.RequireConfirmation(
                    PendingActionConfirmation.CallNumber(displayName = callTarget, phoneNumber = digitsOnly)
                )
            }
            if (!hasContactsPermission()) {
                return VoiceActionParseResult.NeedContactsPermission(contactQuery = callTarget, isSms = false)
            }
            val contact = searchContacts(callTarget).firstOrNull()
            if (contact != null) {
                return VoiceActionParseResult.RequireConfirmation(
                    PendingActionConfirmation.CallNumber(contact.displayName, contact.phoneNumber)
                )
            }
        }

        // 4. SMS preparation with confirmation: "sms Rahul hello" or "Rahul ko sms bhejo hello"
        val smsMatch = Regex("^(?:sms|text message)\\s+(\\S+)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("^(.+?)\\s+(?:ko|को)\\s+(?:sms|message|मैसेज|संदेश)\\s+(?:bhejo|karo|भेजो|करो)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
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

    private fun extractAppTarget(lower: String): String {
        val removePhrases = listOf(
            "nova flow", "nova", "please", "plz", "hey", "krpya", "kripya",
            "कृपया", "जरा", "ज़रा", "भाई", "यार", "मेरा", "मेरी", "फोन में", "phone me", "phone mein",
            "open kar do", "open karo", "chalu karo", "chala do", "khol do", "kholna",
            "शुरू करो", "खोल दो", "खोलिए", "खोलें", "चला दो", "चलाएं", "ओपन करो", "ऑन करो",
            "open", "launch", "start", "play", "kholo", "khol", "chalao", "chala", "chalu",
            "lagao", "dikhao", "karo", "kar", "do", "hai",
            "खोलो", "खोल", "चलाओ", "चला", "लगाओ", "दिखाओ", "ओपन", "करो", "दो", "है", "ना",
            "ऐप", "एप", "एप्प", "app"
        )
        var cleaned = lower.replace(Regex("[।,!?.\"]+"), " ")
        removePhrases.forEach { phrase ->
            cleaned = cleaned.replace(Regex("(^|\\s)${Regex.escape(phrase)}(\\s|$)"), " ")
        }
        return cleaned.trim().replace(Regex("\\s+"), " ")
    }

    private fun resolveKnownAppOrInstalled(target: String): VoiceActionParseResult? {
        val compact = target.replace(" ", "")
        return when {
            containsAny(target, "whatsapp", "watsapp", "whatsap", "व्हाट्सएप", "व्हाट्सऐप", "वाट्सएप") ->
                VoiceActionParseResult.OpenApp("WhatsApp", "com.whatsapp")
            containsAny(target, "instagram", "insta", "इंस्टाग्राम", "इंस्टा") ->
                VoiceActionParseResult.OpenApp("Instagram", "com.instagram.android")
            containsAny(target, "youtube", "you tube", "यूट्यूब", "युट्यूब", "यू ट्यूब", "यु ट्यूब") ||
                compact == "yt" || compact == "यूटीयूब" ->
                VoiceActionParseResult.OpenApp("YouTube", "com.google.android.youtube")
            containsAny(target, "chrome", "क्रोम") ->
                VoiceActionParseResult.OpenApp("Chrome", "com.android.chrome")
            containsAny(target, "play store", "playstore", "प्ले स्टोर") ->
                VoiceActionParseResult.OpenApp("Play Store", "com.android.vending")
            containsAny(target, "maps", "google maps", "मैप्स") ->
                VoiceActionParseResult.OpenApp("Maps", "com.google.android.apps.maps")
            containsAny(target, "gmail", "जीमेल") ->
                VoiceActionParseResult.OpenApp("Gmail", "com.google.android.gm")
            containsAny(target, "camera", "कैमरा") ->
                VoiceActionParseResult.OpenCamera
            target in listOf("game", "games", "khel", "गेम", "गेम्स", "खेल") ->
                VoiceActionParseResult.OpenGames
            else -> {
                val installed = getInstalledLaunchableApps()
                val matched = installed.firstOrNull { app ->
                    val labelLower = app.label.lowercase()
                    val labelCompact = labelLower.replace(" ", "")
                    labelLower == target ||
                        labelCompact == compact ||
                        target in labelLower ||
                        compact in labelCompact ||
                        (labelLower.length >= 3 && labelLower in target)
                }
                if (matched != null) {
                    VoiceActionParseResult.OpenApp(matched.label, matched.packageName)
                } else {
                    null
                }
            }
        }
    }

    private fun extractCallTarget(text: String): String? {
        Regex("^(?:call|dial|phone karo|call karo)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { return it.groupValues[1].trim() }
        Regex("^(.+?)\\s+(?:ko|pe|par|को|पर)\\s+(?:call|phone|dial|कॉल|फ़ोन|फोन)\\s*(?:karo|lagao|kar do|करो|लगाओ|कर दो)?$", RegexOption.IGNORE_CASE)
            .find(text)?.let { return it.groupValues[1].trim() }
        return null
    }

    private fun containsAny(text: String, vararg tokens: String): Boolean {
        return tokens.any { it in text }
    }

    private fun launchAppOrWeb(packageName: String, fallbackUrl: String): Boolean {
        return launchApp(packageName) || openUrl(fallbackUrl)
    }
}
