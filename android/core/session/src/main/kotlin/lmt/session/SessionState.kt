package lmt.session

import lmt.protocol.Segment
import lmt.protocol.ServerMessage
import lmt.protocol.Speaker

enum class Connection { Connecting, Connected, Disconnected, Unauthorized, CertMismatch }

/** A run of consecutive segments from one speaker, close enough in time to read as one paragraph. */
data class Paragraph(val speaker: String, val channel: String, val segments: List<Segment>) {
    val key: String get() = "${segments.first().id}"
}

data class SessionState(
    val connection: Connection = Connection.Connecting,
    val protocolTooNew: Boolean = false,
    val engineStatus: String = "",
    /** `en-US`, `ja-JP`, `auto` or `mix`, as the engine reports it. */
    val language: String = "",
    val recording: Boolean = false,
    val title: String = "",
    val segments: List<Segment> = emptyList(),
    val names: Map<String, String> = emptyMap(),
    /** Words still being spoken, by channel ("sys", "mic"). Replaced, never appended. */
    val partial: Map<String, String> = emptyMap(),
    val lag: Double = 0.0,
    /** Loudness 0..1 of the microphone and of the system audio, about five times a second while recording. */
    val micLevel: Double = 0.0,
    val sysLevel: Double = 0.0,
    val elapsed: Double = 0.0,
    val notice: String = "",
    val noticeIsError: Boolean = false,
) {
    fun speakerName(key: String): String = names[key] ?: when (key) {
        "you" -> "You"
        "others" -> "Others"
        else -> key
    }

    fun paragraphs(maxGap: Double = 2.0): List<Paragraph> {
        val out = ArrayList<Paragraph>()
        for (s in segments) {
            val last = out.lastOrNull()
            if (last != null && last.speaker == s.speaker && s.start - last.segments.last().end <= maxGap) {
                out[out.lastIndex] = last.copy(segments = last.segments + s)
            } else out += Paragraph(s.speaker, s.channel, listOf(s))
        }
        return out
    }
}

/** Pure reducer: the whole client-side meaning of the protocol lives here, so it is easy to test. */
fun SessionState.reduce(m: ServerMessage): SessionState = when (m) {
    is ServerMessage.State -> if (m.protocol > lmt.protocol.SUPPORTED_PROTOCOL) copy(protocolTooNew = true) else
        copy(
            protocolTooNew = false, engineStatus = m.engine.status, language = m.engine.language, recording = m.recording,
            title = m.session?.title ?: "", segments = m.session?.segments ?: emptyList(),
            names = namesOf(m.session?.names, m.session?.speakers),
            partial = if (m.recording) partial else emptyMap(),
            notice = if (m.engine.error.isNotEmpty()) m.engine.error else notice,
            noticeIsError = m.engine.error.isNotEmpty() || noticeIsError,
        )
    is ServerMessage.Recording -> copy(
        recording = m.recording, partial = emptyMap(),
        // a new recording starts with an empty transcript; a stop carries the final snapshot
        segments = m.session?.segments ?: segments, title = m.session?.title ?: title,
        names = if (m.session != null) namesOf(m.session!!.names, m.session!!.speakers) else names,
        elapsed = if (m.recording) 0.0 else elapsed, notice = "", noticeIsError = false,
    )
    is ServerMessage.Partial -> copy(partial = if (m.text.isEmpty()) partial - m.channel else partial + (m.channel to m.text))
    is ServerMessage.Final -> {
        val known = segments.mapTo(HashSet()) { it.id }
        val merged = segments + m.segments.filter { known.add(it.id) }
        copy(segments = merged, names = if (m.speakers.isEmpty()) names else names + m.speakers.associate { it.key to it.name })
    }
    is ServerMessage.Speakers -> copy(names = names + m.speakers.associate { it.key to it.name })
    is ServerMessage.Title -> copy(title = m.title)
    is ServerMessage.Levels -> copy(lag = m.lag, elapsed = m.elapsed, micLevel = m.mic.coerceIn(0.0, 1.0), sysLevel = m.sys.coerceIn(0.0, 1.0))
    is ServerMessage.Notice -> copy(notice = m.message, noticeIsError = m.error)
    is ServerMessage.Ambient, is ServerMessage.Gpu, is ServerMessage.Unknown -> this
}

private fun namesOf(names: Map<String, String>?, speakers: List<Speaker>?): Map<String, String> =
    (names ?: emptyMap()) + (speakers ?: emptyList()).associate { it.key to it.name }
