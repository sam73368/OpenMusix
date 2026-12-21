/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.ai.AiConfig
import moe.rukamori.archivetune.shared.ai.AiLyricsService
import moe.rukamori.archivetune.shared.ai.AiProvider
import moe.rukamori.archivetune.shared.lyrics.LyricsExtras
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsExtrasTest {
    @Test
    fun detectsScriptsThatNeedRomanization() {
        assertTrue(LyricsExtras.needsRomanization("夜に駆ける"))
        assertTrue(LyricsExtras.needsRomanization("사랑해"))
        assertTrue(LyricsExtras.needsRomanization("Привет"))
        assertFalse(LyricsExtras.needsRomanization("Les autres c'est nous, à côté"))
        assertFalse(LyricsExtras.needsRomanization("Việt Nam"))
    }

    @Test
    fun parsesJsonArrayFromChattyAnswer() {
        val service = AiLyricsService()
        assertEquals(listOf("un", "deux"), service.parseArray("Voici :\n```json\n[\"un\", \"deux\"]\n```", 2))
        assertFailsWith<Exception> { service.parseArray("[\"un\"]", 2) }
    }

    @Test
    fun deepLCodesAndConfig() {
        assertEquals("FR", AiLyricsService.deepLLanguageCode("French"))
        assertEquals("EN-US", AiLyricsService.deepLLanguageCode("English"))
        assertEquals("JA", AiLyricsService.deepLLanguageCode("Japanese"))
        assertFalse(AiConfig(AiProvider.CHATGPT, "", "", "").canCall)
        assertTrue(AiConfig(AiProvider.DEEPL, "k:fx", "", "").canCall)
        assertFalse(AiConfig(AiProvider.DEEPL, "k:fx", "", "").canRomanize)
        assertFalse(AiConfig(AiProvider.CUSTOM, "k", "m", "").canCall)
    }
}
