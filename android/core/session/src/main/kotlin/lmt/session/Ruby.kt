package lmt.session

/** A piece of a caption line: plain text, or kanji with its reading to draw above it. */
data class Run(val text: String, val reading: String? = null)

/**
 * The server sends `ruby` as (surface, reading) pairs for the kanji words only. Walk the text and put the
 * pairs back where they occur; everything between them is plain. A pair that cannot be found is skipped,
 * so a mismatch degrades to unannotated text instead of losing words.
 */
fun rubyRuns(text: String, ruby: List<List<String>>): List<Run> {
    if (ruby.isEmpty()) return listOf(Run(text))
    val out = ArrayList<Run>()
    var pos = 0
    for (pair in ruby) {
        if (pair.size < 2 || pair[0].isEmpty()) continue
        val at = text.indexOf(pair[0], pos)
        if (at < 0) continue
        if (at > pos) out += Run(text.substring(pos, at))
        out += Run(pair[0], pair[1].takeIf { it.isNotEmpty() })
        pos = at + pair[0].length
    }
    if (pos < text.length) out += Run(text.substring(pos))
    return out.ifEmpty { listOf(Run(text)) }
}
