package lmt.session

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Which backend produces captions. Laptop is always the default (Roadmap D6). */
enum class EngineMode(val label: String) {
    Laptop("Laptop"),
    OnDevice("On this phone"),
    Cloud("Cloud (your key)"),
}

/** Supported bring-your-own-key cloud transcription providers (Roadmap A3d / D6). */
enum class CloudProvider(val label: String, val model: String, val costNote: String, val privacyNote: String) {
    Gemini(
        label = "Gemini Live",
        model = "gemini-3.5-transcribe-live",
        costNote = "Free tier is rate-limited and may stutter on live streams; paid API is billed by Google (Google AI Pro does not include API access).",
        privacyNote = "Your microphone audio is sent directly to Google. On Gemini's free tier, Google may use audio to improve its products.",
    ),
    OpenAi(
        label = "OpenAI Realtime",
        model = "gpt-live-transcribe",
        costNote = "Pay-as-you-go API (about $0.017/min; ChatGPT Plus does not include API access).",
        privacyNote = "Your microphone audio is sent directly to OpenAI using your API key.",
    ),
}

/** Supported BCP-47 languages for Android's built-in on-device recognizer (Phase A3a). */
enum class StandaloneLang(val bcp47: String, val shortCode: String, val label: String) {
    Indonesian("id-ID", "id", "Indonesian"),
    Japanese("ja-JP", "ja", "Japanese"),
    English("en-US", "en", "English"),
}

/** Pure-Kotlin frame builders and parsers for Gemini Live & OpenAI Realtime (Roadmap A3d). */
object CloudProtocol {
    private val json = Json { ignoreUnknownKeys = true }

    fun geminiWsUrl(apiKey: String): String =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"

    fun geminiSetupFrame(model: String = CloudProvider.Gemini.model, lang: StandaloneLang = StandaloneLang.Indonesian): String =
        buildJsonObject {
            put("setup", buildJsonObject {
                put("model", "models/$model")
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray { add(JsonPrimitive("TEXT")) })
                })
                put("inputAudioTranscription", buildJsonObject {})
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", "Transcribe the spoken audio accurately in ${lang.label} (primary), Japanese, or English. Output only the transcript text.")
                        })
                    })
                })
            })
        }.toString()

    fun geminiAudioChunkFrame(pcm16kBase64: String): String =
        buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("mediaChunks", buildJsonArray {
                    add(buildJsonObject {
                        put("mimeType", "audio/pcm;rate=16000")
                        put("data", pcm16kBase64)
                    })
                })
            })
        }.toString()

    /** Returns (text, isFinal) from a Gemini Live server JSON frame, or null if not a transcript frame. */
    fun parseGeminiFrame(raw: String): Pair<String, Boolean>? {
        val obj = try { json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null } ?: return null
        val sc = obj["serverContent"] as? JsonObject ?: return null
        val turnComplete = (sc["turnComplete"] as? JsonPrimitive)?.content == "true"
        val inputTx = (sc["inputTranscription"] as? JsonObject)?.get("text") as? JsonPrimitive
        if (inputTx != null && inputTx.content.isNotBlank()) return inputTx.content.trim() to turnComplete
        val parts = (sc["modelTurn"] as? JsonObject)?.get("parts") as? JsonArray ?: return null
        val text = parts.mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.content }.joinToString("").trim()
        return if (text.isNotEmpty()) text to turnComplete else null
    }

    fun openAiWsUrl(): String = "wss://api.openai.com/v1/realtime?intent=transcription"

    fun openAiSessionUpdateFrame(model: String = CloudProvider.OpenAi.model, lang: StandaloneLang = StandaloneLang.Indonesian): String =
        buildJsonObject {
            put("type", "transcription_session.update")
            put("session", buildJsonObject {
                put("input_audio_format", "pcm16")
                put("input_audio_transcription", buildJsonObject {
                    put("model", model)
                    put("language", lang.shortCode)
                })
                put("turn_detection", buildJsonObject {
                    put("type", "server_vad")
                })
            })
        }.toString()

    fun openAiAudioAppendFrame(pcmBase64: String): String =
        buildJsonObject {
            put("type", "input_audio_buffer.append")
            put("audio", pcmBase64)
        }.toString()

    /** Returns (text, isFinal) from an OpenAI Realtime transcription event, or null if unrelated. */
    fun parseOpenAiFrame(raw: String): Pair<String, Boolean>? {
        val obj = try { json.parseToJsonElement(raw) as? JsonObject } catch (_: Exception) { null } ?: return null
        val type = (obj["type"] as? JsonPrimitive)?.content ?: return null
        return when (type) {
            "conversation.item.input_audio_transcription.delta" -> {
                val d = (obj["delta"] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() } ?: return null
                d to false
            }
            "conversation.item.input_audio_transcription.completed" -> {
                val t = (obj["transcript"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                t to true
            }
            else -> null
        }
    }
}
