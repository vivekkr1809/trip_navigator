package com.tripnavigator.app.data

import com.tripnavigator.app.data.enrich.FunFacts
import com.tripnavigator.app.data.enrich.PlaceKeys
import com.tripnavigator.app.data.enrich.TextMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAndFactsTest {
    @Test fun similarityIgnoresAccentsCaseAndFillerWords() {
        assertEquals(1.0, TextMatch.similarity("Belém Tower", "Belem tower"), 0.0)
        assertTrue(TextMatch.similarity("Time Out Market", "Time Out Market Lisboa") > 0.8)
        assertTrue(TextMatch.similarity("Castelo de São Jorge", "São Jorge Castle") >= 0.5)
        assertEquals(0.0, TextMatch.similarity("Pena Palace", "Lisbon Cathedral"), 0.0)
    }

    @Test fun funFactsPreferStoriesAndSkipTheSummary() {
        val summary = "Belém Tower is a 16th-century fortification in Lisbon."
        val intro = "Belém Tower is a 16th-century fortification in Lisbon. It is made of stone. " +
            "The tower was built between 1514 and 1519 as part of the city's defences. " +
            "It is one of the most famous landmarks of the Portuguese Age of Discovery and a UNESCO World Heritage Site. " +
            "It has a gift shop."
        val facts = FunFacts.pick(intro, summary)
        assertEquals(2, facts.size)
        assertTrue(facts[0].startsWith("The tower was built"))
        assertTrue(facts[1].contains("UNESCO"))
    }

    @Test fun placeKeysAndSearchText() {
        assertEquals(PlaceKeys.key("Pena  Palace", "Sintra"), PlaceKeys.key("pena palace", "sintra"))
        assertEquals("Pena Palace, Sintra", PlaceKeys.searchText("Pena Palace", "Sintra"))
        assertEquals("Lisbon Oceanarium", PlaceKeys.searchText("Lisbon Oceanarium", "Lisbon"))
    }
}
