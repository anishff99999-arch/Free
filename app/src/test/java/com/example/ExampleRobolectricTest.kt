package com.example

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.domain.PendingActionConfirmation
import com.example.phonecontrol.PhoneControlManager
import com.example.phonecontrol.VoiceActionParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Nova Flow AI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Nova Flow AI", appName)
    }

    @Test
    fun `phone control parses English and Hinglish app launch commands`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = PhoneControlManager(context)

        val wa = manager.tryParseDeviceCommand("open WhatsApp")
        assertTrue(wa is VoiceActionParseResult.OpenApp)
        assertEquals("com.whatsapp", (wa as VoiceActionParseResult.OpenApp).packageName)

        val yt = manager.tryParseDeviceCommand("YouTube kholo")
        assertTrue(yt is VoiceActionParseResult.OpenApp)
        assertEquals("com.google.android.youtube", (yt as VoiceActionParseResult.OpenApp).packageName)

        val ig = manager.tryParseDeviceCommand("launch instagram")
        assertTrue(ig is VoiceActionParseResult.OpenApp)
        assertEquals("com.instagram.android", (ig as VoiceActionParseResult.OpenApp).packageName)
    }

    @Test
    fun `phone control parses settings and requires confirmation for dial and sms`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = PhoneControlManager(context)

        val wifi = manager.tryParseDeviceCommand("open wifi settings")
        assertTrue(wifi is VoiceActionParseResult.OpenSettingsScreen)
        assertEquals(
            Settings.ACTION_WIFI_SETTINGS,
            (wifi as VoiceActionParseResult.OpenSettingsScreen).action
        )

        val call = manager.tryParseDeviceCommand("call +91 9876543210")
        assertTrue(call is VoiceActionParseResult.RequireConfirmation)
        val callAction = (call as VoiceActionParseResult.RequireConfirmation).confirmation
        assertTrue(callAction is PendingActionConfirmation.CallNumber)
        assertEquals("+919876543210", (callAction as PendingActionConfirmation.CallNumber).phoneNumber)

        val sms = manager.tryParseDeviceCommand("sms 9876543210 Namaste from Nova")
        assertTrue(sms is VoiceActionParseResult.RequireConfirmation)
        val smsAction = (sms as VoiceActionParseResult.RequireConfirmation).confirmation
        assertTrue(smsAction is PendingActionConfirmation.PrepareSms)
        assertEquals("Namaste from Nova", (smsAction as PendingActionConfirmation.PrepareSms).body)

        val normalChat = manager.tryParseDeviceCommand("Explain Kotlin coroutines in Hindi")
        assertEquals(VoiceActionParseResult.NotADeviceCommand, normalChat)
    }

    @Test
    fun `phone control parses Hindi Devanagari and natural Hinglish app commands`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = PhoneControlManager(context)

        val hindiWa = manager.tryParseDeviceCommand("व्हाट्सएप खोलो")
        assertTrue(hindiWa is VoiceActionParseResult.OpenApp)
        assertEquals("com.whatsapp", (hindiWa as VoiceActionParseResult.OpenApp).packageName)

        val hindiYt = manager.tryParseDeviceCommand("यूट्यूब चलाओ")
        assertTrue(hindiYt is VoiceActionParseResult.OpenApp)
        assertEquals("com.google.android.youtube", (hindiYt as VoiceActionParseResult.OpenApp).packageName)

        val hinglishIg = manager.tryParseDeviceCommand("Instagram open kar do")
        assertTrue(hinglishIg is VoiceActionParseResult.OpenApp)
        assertEquals("com.instagram.android", (hinglishIg as VoiceActionParseResult.OpenApp).packageName)

        val games = manager.tryParseDeviceCommand("games kholo")
        assertEquals(VoiceActionParseResult.OpenGames, games)

        val hindiCall = manager.tryParseDeviceCommand("9876543210 पर कॉल करो")
        assertTrue(hindiCall is VoiceActionParseResult.RequireConfirmation)
        val callAction = (hindiCall as VoiceActionParseResult.RequireConfirmation).confirmation
        assertTrue(callAction is PendingActionConfirmation.CallNumber)
        assertEquals("9876543210", (callAction as PendingActionConfirmation.CallNumber).phoneNumber)
    }
}
