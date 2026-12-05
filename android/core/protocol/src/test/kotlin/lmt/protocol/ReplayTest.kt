package lmt.protocol

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Same recorded replay the Python backend tests validate against protocol/schema/v1.json. */
class ReplayTest {
    private val lines = File("../../../protocol/fixtures/v1_replay.jsonl").readLines().filter(String::isNotBlank)

    @Test fun everyLineParses() {
        assertTrue(lines.size > 50)
        lines.forEach { assertNotNull(Protocol.parse(it), "failed: ${it.take(120)}") }
    }

    @Test fun coversTheAwkwardCases() {
        val msgs = lines.map { Protocol.parse(it)!! }
        assertTrue(msgs.any { it is ServerMessage.Unknown && it.type == "future_feature" })
        val segs = msgs.filterIsInstance<ServerMessage.Final>().flatMap { it.segments }
        assertTrue(segs.any { it.lang == "" && it.ruby.isEmpty() }, "legacy segment gets defaults")
        assertTrue(segs.any { it.ruby.isNotEmpty() && it.romaji.isNotEmpty() && it.lang == "ja" })
        assertTrue(segs.any { it.lang == "id" })
        val amb = msgs.filterIsInstance<ServerMessage.Ambient>()
        assertTrue(amb.isNotEmpty() && amb.all { (it.last?.text?.length ?: 0) <= 240 })
    }

    @Test fun brokenFramesAreDroppedNotFatal() {
        listOf("", "not json", "[1]", "null", "{}", """{"type":5}""", """{"type":"final","segments":"x"}""").forEach { assertNull(Protocol.parse(it), it) }
    }

    @Test fun nullsAndMissingFieldsGetDefaults() {
        val s = Protocol.parse("""{"type":"state","protocol":1,"engine":{"status":"ready","language":"mix"},"recording":false,"session":null}""")
        assertEquals(false, (s as ServerMessage.State).recording)
        assertNull(s.session)
        val a = Protocol.parse("""{"type":"ambient","protocol":1,"seq":1,"recording":false,"started_at":null,"lag":0.0}""") as ServerMessage.Ambient
        assertNull(a.startedAt); assertNull(a.last)
    }

    @Test fun commandsAreValidJsonTheServerAccepts() {
        assertEquals("""{"type":"stop"}""", Commands.stop())
        assertTrue(Commands.start("mic0", null, "mix").contains(""""sys":"""""))
    }
}
