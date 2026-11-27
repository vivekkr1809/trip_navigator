package com.tripnavigator.app.data.enrich

/**
 * Picks a few "did you know" sentences from a Wikipedia lead section: the ones with
 * superlatives, dates, records or stories, skipping what the short summary already says.
 */
object FunFacts {
    private val interesting = Regex(
        """\b(oldest|largest|biggest|tallest|highest|longest|smallest|deepest|first|only|famous|famously|""" +
            """unesco|world heritage|legend|legendary|named after|nicknamed|originally|once|world's|record|""" +
            """inspired|million|visitors|survived|earthquake|built|founded|designed|commissioned|rebuilt|""" +
            """century|believed|said to|myth|secret|hidden|unique)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val year = Regex("""\b(1[0-9]{3}|20[0-9]{2})\b""")

    fun sentences(text: String): List<String> =
        text.replace(Regex("\\s+"), " ")
            .split(Regex("""(?<=[.!?])\s+(?=[A-Z0-9"“])"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun pick(intro: String?, summary: String?, max: Int = 3): List<String> {
        if (intro.isNullOrBlank()) return emptyList()
        val already = summary?.let { sentences(it).toSet() }.orEmpty()
        val candidates = sentences(intro).withIndex()
            .filter { (_, s) -> s !in already && s.length in 40..260 && !s.endsWith(":") }
            .map { (i, s) -> Triple(i, s, interesting.findAll(s).count() + (if (year.containsMatchIn(s)) 1 else 0)) }
            .filter { it.third > 0 }
        return candidates.sortedByDescending { it.third }.take(max).sortedBy { it.first }.map { it.second }
    }
}
