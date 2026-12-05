package lmt.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** Highest protocol major version this client understands (docs/protocol.md). */
const val SUPPORTED_PROTOCOL = 1

@Serializable
data class Segment(
    val id: Int,
    val channel: String,
    val speaker: String,
    val text: String,
    val start: Double,
    val end: Double,
    val romaji: String = "",
    val lang: String = "",
    /** Pairs of (surface, furigana). Empty unless the text contains kanji. */
    val ruby: List<List<String>> = emptyList(),
)

@Serializable
data class Speaker(val key: String, val name: String, val words: Int = 0, val share: Double = 0.0)

@Serializable
data class Session(
    @SerialName("session_id") val sessionId: String,
    val title: String = "",
    val segments: List<Segment> = emptyList(),
    val names: Map<String, String> = emptyMap(),
    val speakers: List<Speaker> = emptyList(),
)

@Serializable
data class Engine(val status: String = "", val language: String = "", val error: String = "", val detail: String = "")

@Serializable
data class AmbientLast(val speaker: String = "", val name: String = "", val text: String = "", val lang: String = "")

/** Everything the server can send. Unknown types become [Unknown] and must be ignored by callers. */
sealed interface ServerMessage {
    data class State(val protocol: Int, val engine: Engine, val recording: Boolean, val session: Session?) : ServerMessage
    data class Recording(val recording: Boolean, val session: Session?) : ServerMessage
    data class Partial(val channel: String, val text: String) : ServerMessage
    data class Final(val segments: List<Segment>, val speakers: List<Speaker>) : ServerMessage
    data class Speakers(val speakers: List<Speaker>) : ServerMessage
    data class Title(val title: String) : ServerMessage
    data class Levels(val mic: Double, val sys: Double, val lag: Double, val elapsed: Double) : ServerMessage
    data class Ambient(
        val seq: Int, val recording: Boolean, val startedAt: Double?, val lag: Double, val last: AmbientLast?,
    ) : ServerMessage
    data class Gpu(val present: Boolean) : ServerMessage
    data class Notice(val error: Boolean, val message: String) : ServerMessage
    data class Unknown(val type: String) : ServerMessage
}

object Protocol {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    /** Returns null for text that is not a JSON object with a string `type` (a broken frame is dropped, not fatal). */
    fun parse(text: String): ServerMessage? {
        val obj = try { json.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null } ?: return null
        val t = obj["type"] as? kotlinx.serialization.json.JsonPrimitive
        val type = t?.takeIf { it.isString }?.content ?: return null
        return try { decode(type, obj) } catch (_: Exception) { null }
    }

    private inline fun <reified T> JsonObject.field(name: String): T? =
        this[name]?.takeIf { it.toString() != "null" }?.let { json.decodeFromJsonElement<T>(it) }

    private fun decode(type: String, o: JsonObject): ServerMessage = when (type) {
        "state" -> ServerMessage.State(
            protocol = o.field<Int>("protocol") ?: 1,
            engine = o.field<Engine>("engine") ?: Engine(),
            recording = o.field<Boolean>("recording") ?: false,
            session = o.field<Session>("session"),
        )
        "recording" -> ServerMessage.Recording(o.field<Boolean>("recording") ?: false, o.field<Session>("session"))
        "partial" -> ServerMessage.Partial(o.field<String>("channel") ?: "sys", o.field<String>("text") ?: "")
        "final" -> ServerMessage.Final(o.field<List<Segment>>("segments") ?: emptyList(), o.field<List<Speaker>>("speakers") ?: emptyList())
        "speakers" -> ServerMessage.Speakers(o.field<List<Speaker>>("speakers") ?: emptyList())
        "title" -> ServerMessage.Title(o.field<String>("title") ?: "")
        "levels" -> ServerMessage.Levels(
            o.field<Double>("mic") ?: 0.0, o.field<Double>("sys") ?: 0.0, o.field<Double>("lag") ?: 0.0, o.field<Double>("elapsed") ?: 0.0,
        )
        "ambient" -> ServerMessage.Ambient(
            seq = o.field<Int>("seq") ?: 0, recording = o.field<Boolean>("recording") ?: false,
            startedAt = o.field<Double>("started_at"), lag = o.field<Double>("lag") ?: 0.0, last = o.field<AmbientLast>("last"),
        )
        "gpu" -> ServerMessage.Gpu(o["gpu"] != null && o["gpu"].toString() != "null")
        "warn" -> ServerMessage.Notice(false, o.field<String>("message") ?: "")
        "error" -> ServerMessage.Notice(true, o.field<String>("message") ?: "")
        else -> ServerMessage.Unknown(type)
    }
}

/** Client to server. */
object Commands {
    fun start(mic: String?, sys: String?, language: String, title: String = ""): String = obj(
        "type" to "start", "mic" to (mic ?: ""), "sys" to (sys ?: ""), "language" to language, "title" to title,
    )
    fun stop(): String = obj("type" to "stop")
    fun title(title: String): String = obj("type" to "title", "title" to title)
    fun rename(key: String, name: String): String = obj("type" to "rename", "key" to key, "name" to name)

    private fun obj(vararg pairs: Pair<String, String>): String =
        JsonObject(pairs.associate { it.first to kotlinx.serialization.json.JsonPrimitive(it.second) }).toString()
}
