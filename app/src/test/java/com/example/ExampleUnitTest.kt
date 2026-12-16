package com.example

import com.example.avatar.OrbStateHolder
import com.example.domain.AiProvider
import com.example.domain.LanguageMode
import com.example.domain.MemoryCategory
import com.example.domain.OrbSize
import com.example.domain.OrbState
import com.example.domain.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `domain enum mappings fallback safely`() {
        assertEquals(AiProvider.GEMINI, AiProvider.fromId("gemini"))
        assertEquals(AiProvider.OPENAI, AiProvider.fromId("openai"))
        assertEquals(AiProvider.CLAUDE, AiProvider.fromId("claude"))
        assertEquals(AiProvider.PROXY, AiProvider.fromId("proxy"))
        assertEquals(AiProvider.GEMINI, AiProvider.fromId("unknown"))

        assertEquals(LanguageMode.AUTO, LanguageMode.fromId("invalid"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromId("invalid"))
        assertEquals(OrbSize.MEDIUM, OrbSize.fromId("invalid"))
        assertEquals(MemoryCategory.FACT, MemoryCategory.fromId("invalid"))
    }

    @Test
    fun `orb state holder updates state and audio level`() {
        OrbStateHolder.setOrbState(OrbState.LISTENING, "Listening")
        OrbStateHolder.setAudioLevel(0.85f)
        assertEquals(OrbState.LISTENING, OrbStateHolder.orbState.value)
        assertEquals("Listening", OrbStateHolder.statusSubtitle.value)
        assertTrue(OrbStateHolder.audioLevel.value > 0.8f)

        OrbStateHolder.setAudioLevel(2.5f)
        assertEquals(1.0f, OrbStateHolder.audioLevel.value, 0.001f)

        OrbStateHolder.setOrbState(OrbState.IDLE, "Tap orb for Nova Flow")
        OrbStateHolder.setAudioLevel(0f)
        assertEquals(OrbState.IDLE, OrbStateHolder.orbState.value)
    }
}
