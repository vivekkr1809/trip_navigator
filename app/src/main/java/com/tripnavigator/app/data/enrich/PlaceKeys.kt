package com.tripnavigator.app.data.enrich

/** Places are cached by what is looked up, so the same query in two trips is fetched once. */
object PlaceKeys {
    fun key(query: String, cityHint: String?): String =
        listOf(query, cityHint.orEmpty()).joinToString("|") { it.trim().lowercase().replace(Regex("\\s+"), " ") }

    /** Text sent to the map search: the query plus its city when the query doesn't name it. */
    fun searchText(query: String, cityHint: String?): String =
        if (cityHint.isNullOrBlank() || query.contains(cityHint, ignoreCase = true)) query else "$query, $cityHint"
}
