package com.jarvis.assistant

import com.jarvis.assistant.voice.ConfirmationDecision
import com.jarvis.assistant.voice.VoiceCommandAction
import com.jarvis.assistant.voice.VoiceCommandRouter
import com.jarvis.assistant.voice.VoiceRouteResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceCommandRouterTest {

    private val router = VoiceCommandRouter(
        clockMillisProvider = { 1_700_000_000_000L },
        localeProvider = { Locale.US }
    )

    @Test
    fun `general commands route to expected local actions`() {
        val greet = router.route("Hello JARVIS")
        assertTrue(greet is VoiceRouteResult.ExecuteAction)
        assertEquals(VoiceCommandAction.GREET_JARVIS, (greet as VoiceRouteResult.ExecuteAction).action)

        val howAreYou = router.route("Hey JARVIS, how are you?")
        assertEquals(
            VoiceCommandAction.STATUS_HOW_ARE_YOU,
            (howAreYou as VoiceRouteResult.ExecuteAction).action
        )

        val timeResult = router.route("Tell me the time")
        assertEquals(VoiceCommandAction.TELL_TIME, (timeResult as VoiceRouteResult.ExecuteAction).action)
        assertTrue(timeResult.spokenFeedback.contains("The current time is"))

        val dateResult = router.route("Tell me today's date")
        assertEquals(VoiceCommandAction.TELL_DATE, (dateResult as VoiceRouteResult.ExecuteAction).action)
        assertTrue(dateResult.spokenFeedback.contains("Today is"))
    }

    @Test
    fun `navigation and voice control commands route accurately`() {
        val navSettings = router.route("Please open settings")
        assertEquals(VoiceCommandAction.OPEN_SETTINGS, (navSettings as VoiceRouteResult.ExecuteAction).action)

        val navVoice = router.route("Open voice settings")
        assertEquals(VoiceCommandAction.OPEN_VOICE_SETTINGS, (navVoice as VoiceRouteResult.ExecuteAction).action)

        val navChat = router.route("Open text chat")
        assertEquals(VoiceCommandAction.OPEN_CHAT, (navChat as VoiceRouteResult.ExecuteAction).action)

        val navGemini = router.route("Open Gemini settings")
        assertEquals(VoiceCommandAction.OPEN_GEMINI_SETTINGS, (navGemini as VoiceRouteResult.ExecuteAction).action)

        val navAppearance = router.route("Open appearance settings")
        assertEquals(VoiceCommandAction.OPEN_APPEARANCE_SETTINGS, (navAppearance as VoiceRouteResult.ExecuteAction).action)

        val mute = router.route("Mute your voice")
        assertEquals(VoiceCommandAction.MUTE_VOICE, (mute as VoiceRouteResult.ExecuteAction).action)

        val stopSpeak = router.route("Stop speaking")
        assertEquals(VoiceCommandAction.STOP_SPEAKING, (stopSpeak as VoiceRouteResult.ExecuteAction).action)
    }

    @Test
    fun `destructive clear conversation command requires confirmation`() {
        val route = router.route("Clear conversation")
        assertTrue(route is VoiceRouteResult.NeedsConfirmation)
        assertEquals(
            VoiceCommandAction.CLEAR_CONVERSATION,
            (route as VoiceRouteResult.NeedsConfirmation).action
        )

        assertEquals(ConfirmationDecision.CONFIRMED, router.resolveConfirmationResponse("Yes, confirm"))
        assertEquals(ConfirmationDecision.CONFIRMED, router.resolveConfirmationResponse("confirm"))
        assertEquals(ConfirmationDecision.CANCELLED, router.resolveConfirmationResponse("Cancel"))
        assertEquals(ConfirmationDecision.UNRELATED, router.resolveConfirmationResponse("Tell me about Mars"))
    }

    @Test
    fun `explanatory questions and normal queries pass through to Gemini`() {
        val explain = router.route("Explain how to open settings in Android")
        assertTrue(explain is VoiceRouteResult.SendToGemini)

        val normal = router.route("What is the distance between Earth and Jupiter?")
        assertTrue(normal is VoiceRouteResult.SendToGemini)
        assertEquals("What is the distance between Earth and Jupiter?", (normal as VoiceRouteResult.SendToGemini).text)
    }

    @Test
    fun `urdu commands and confirmations are recognized`() {
        val urduStatus = router.route("آپ کیسے ہیں")
        assertEquals(
            VoiceCommandAction.STATUS_HOW_ARE_YOU,
            (urduStatus as VoiceRouteResult.ExecuteAction).action
        )

        val urduClear = router.route("گفتگو صاف کریں")
        assertTrue(urduClear is VoiceRouteResult.NeedsConfirmation)
        assertEquals(ConfirmationDecision.CONFIRMED, router.resolveConfirmationResponse("ہاں"))
    }
}
