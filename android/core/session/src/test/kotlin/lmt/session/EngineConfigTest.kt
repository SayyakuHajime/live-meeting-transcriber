package lmt.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EngineConfigTest {
    @Test fun standaloneModeIsReadyWithoutPairing() {
        val ready = SessionState(connection = Connection.Connected, engineStatus = "ready")
        assertEquals(HomeStatus.Ready, homeStatus(paired = false, authLost = false, s = ready, standalone = true))
        assertEquals(HomeStatus.Recording, homeStatus(paired = false, authLost = false, s = ready.copy(recording = true), standalone = true))
        assertEquals(HomeStatus.EngineError, homeStatus(paired = false, authLost = false, s = ready.copy(engineStatus = "error"), standalone = true))
        // Laptop mode still requires pairing
        assertEquals(HomeStatus.NotPaired, homeStatus(paired = false, authLost = false, s = ready, standalone = false))
    }

    @Test fun geminiProtocolBuildsAndParsesFrames() {
        val setup = CloudProtocol.geminiSetupFrame(lang = StandaloneLang.Japanese)
        assertTrue(setup.contains("gemini-3.5-transcribe-live"))
        assertTrue(setup.contains("Japanese"))

        val chunk = CloudProtocol.geminiAudioChunkFrame("AAAA")
        assertTrue(chunk.contains("audio/pcm;rate=16000"))
        assertTrue(chunk.contains("AAAA"))

        val partial = CloudProtocol.parseGeminiFrame("""{"serverContent":{"inputTranscription":{"text":"こんにちは"},"turnComplete":false}}""")
        assertEquals("こんにちは" to false, partial)

        val final = CloudProtocol.parseGeminiFrame("""{"serverContent":{"inputTranscription":{"text":"電子処方箋"},"turnComplete":true}}""")
        assertEquals("電子処方箋" to true, final)

        assertNull(CloudProtocol.parseGeminiFrame("""{"setupComplete":{}}"""))
    }

    @Test fun openAiProtocolBuildsAndParsesFrames() {
        val setup = CloudProtocol.openAiSessionUpdateFrame(lang = StandaloneLang.Indonesian)
        assertTrue(setup.contains("gpt-live-transcribe"))
        assertTrue(setup.contains("\"language\":\"id\""))

        val audio = CloudProtocol.openAiAudioAppendFrame("BBBB")
        assertTrue(audio.contains("input_audio_buffer.append"))

        assertEquals("Halo" to false, CloudProtocol.parseOpenAiFrame("""{"type":"conversation.item.input_audio_transcription.delta","delta":"Halo"}"""))
        assertEquals("Halo dunia" to true, CloudProtocol.parseOpenAiFrame("""{"type":"conversation.item.input_audio_transcription.completed","transcript":"Halo dunia"}"""))
        assertNull(CloudProtocol.parseOpenAiFrame("""{"type":"session.created"}"""))
    }
}
