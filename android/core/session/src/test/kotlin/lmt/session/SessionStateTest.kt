package lmt.session

import lmt.protocol.Protocol
import lmt.protocol.Segment
import lmt.protocol.ServerMessage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionStateTest {
    private val replay = File("../../../protocol/fixtures/v1_replay.jsonl").readLines().filter(String::isNotBlank).mapNotNull(Protocol::parse)

    private fun seg(id: Int, speaker: String, start: Double, end: Double, text: String = "x") =
        Segment(id, "sys", speaker, text, start, end)

    @Test fun replayEndsWithTheSameTranscriptTheServerSent() {
        val end = replay.fold(SessionState()) { s, m -> s.reduce(m) }
        val finals = replay.filterIsInstance<ServerMessage.Final>().flatMap { it.segments }
        assertEquals(finals.map { it.id }.distinct().size, end.segments.size)
        assertFalse(end.recording)
        assertTrue(end.partial.isEmpty(), "stop clears the words still being spoken")
        assertTrue(end.segments.any { it.ruby.isNotEmpty() })
    }

    @Test fun partialIsReplacedAndEmptyClearsIt() {
        var s = SessionState().reduce(ServerMessage.Partial("sys", "hel")).reduce(ServerMessage.Partial("sys", "hello"))
        assertEquals("hello", s.partial["sys"])
        s = s.reduce(ServerMessage.Partial("sys", ""))
        assertTrue(s.partial.isEmpty())
    }

    @Test fun duplicateFinalIsIgnored() {
        val f = ServerMessage.Final(listOf(seg(1, "others", 0.0, 1.0)), emptyList())
        assertEquals(1, SessionState().reduce(f).reduce(f).segments.size)
    }

    @Test fun reconnectStateReplacesTheTranscriptWithoutDuplicates() {
        val snap = lmt.protocol.Session("2026-12-06_100000", "T", listOf(seg(1, "others", 0.0, 1.0)))
        val st = ServerMessage.State(1, lmt.protocol.Engine("ready", "mix"), true, snap)
        val s = SessionState().reduce(st).reduce(ServerMessage.Final(listOf(seg(2, "others", 1.0, 2.0)), emptyList())).reduce(st)
        assertEquals(1, s.segments.size)
    }

    @Test fun newerProtocolIsRefused() {
        val s = SessionState().reduce(ServerMessage.State(2, lmt.protocol.Engine("ready", "mix"), true, null))
        assertTrue(s.protocolTooNew)
        assertFalse(s.recording)
    }

    @Test fun paragraphsGroupBySpeakerAndGap() {
        val s = SessionState(segments = listOf(
            seg(1, "others", 0.0, 1.0), seg(2, "others", 2.5, 3.0), seg(3, "others", 6.0, 7.0), seg(4, "you", 7.2, 8.0), seg(5, "others", 8.1, 9.0),
        ))
        assertEquals(listOf(2, 1, 1, 1), s.paragraphs().map { it.segments.size })
    }

    @Test fun speakerNamesFallBackAndRenames() {
        val s = SessionState(names = mapOf("sys:1" to "Budi"))
        assertEquals("Budi", s.speakerName("sys:1")); assertEquals("You", s.speakerName("you")); assertEquals("Others", s.speakerName("others"))
    }

    @Test fun backoffGrowsThenStops() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 15000L, 15000L), (0..5).map { CaptionClient.backoffMillis(it) })
    }

    @Test fun levelsKeepTheLoudnessOfBothChannelsClamped() {
        val s = SessionState().reduce(ServerMessage.Levels(mic = 0.25, sys = 1.7, lag = 0.4, elapsed = 12.0))
        assertEquals(0.25, s.micLevel)
        assertEquals(1.0, s.sysLevel, "values above 1 are clamped")
        assertEquals(12.0, s.elapsed)
    }
}
