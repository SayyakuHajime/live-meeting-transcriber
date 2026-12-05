package lmt.session

import lmt.protocol.Protocol
import lmt.protocol.ServerMessage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class RubyTest {
    @Test fun putsReadingsBackBetweenPlainText() {
        val runs = rubyRuns("電子処方箋トラブルで使えない", listOf(listOf("電子", "でんし"), listOf("処方箋", "しょほうせん"), listOf("使", "つか")))
        assertEquals(listOf(Run("電子", "でんし"), Run("処方箋", "しょほうせん"), Run("トラブルで"), Run("使", "つか"), Run("えない")), runs)
    }

    @Test fun noRubyIsOneRun() = assertEquals(listOf(Run("Selamat pagi")), rubyRuns("Selamat pagi", emptyList()))

    @Test fun aPairThatIsNotInTheTextIsSkippedNotFatal() =
        assertEquals(listOf(Run("今日は")), rubyRuns("今日は", listOf(listOf("明日", "あした"))).map { Run(it.text) })

    @Test fun concatenatingRunsAlwaysGivesTheOriginalText() {
        val msgs = File("../../../protocol/fixtures/v1_replay.jsonl").readLines().filter(String::isNotBlank).mapNotNull(Protocol::parse)
        for (s in msgs.filterIsInstance<ServerMessage.Final>().flatMap { it.segments })
            assertEquals(s.text, rubyRuns(s.text, s.ruby).joinToString("") { it.text }, s.text)
    }
}
