package com.tripnavigator.app.data.enrich

import java.text.Normalizer

/** Fuzzy name comparison used to decide whether a Wikipedia article is about a place. */
object TextMatch {
    private val stopWords = setOf(
        "the", "of", "a", "an", "and", "at", "in", "de", "da", "do", "das", "dos", "la", "le", "les",
        "el", "los", "las", "di", "del", "della", "von", "van", "der", "den", "du", "des", "e", "y",
    )

    fun tokens(s: String): Set<String> =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("\\(.*?\\)"), " ")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length > 1 && it !in stopWords }
            .toSet()

    /** Dice coefficient on word tokens: 1.0 for the same name, 0.0 for nothing in common. */
    fun similarity(a: String, b: String): Double {
        val ta = tokens(a)
        val tb = tokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        return 2.0 * ta.intersect(tb).size / (ta.size + tb.size)
    }
}
