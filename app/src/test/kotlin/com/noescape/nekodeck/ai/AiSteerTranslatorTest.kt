package com.noescape.nekodeck.ai

import com.noescape.nekodeck.ml.SteerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSteerTranslatorTest {
    @Test
    fun `parseAiJson parses valid json and clamps bounds`() {
        val raw =
            """
            ```json
            {
              "label": "Rainy Night Drive",
              "energyDelta": -1.8,
              "noveltyBias": 0.45,
              "markovWeightMultiplier": 2.9,
              "diversityPenalty": 0.01,
              "languageFilter": "punjabi",
              "includeKeywords": ["lofi", "night", "rain"],
              "excludeKeywords": ["screamo"],
              "searchQueryHint": "punjabi lofi night drive"
            }
            ```
            """.trimIndent()

        val parsed = AiSteerTranslator.parseAiJson(raw, "rainy night")
        assertNotNull(parsed)
        parsed!!
        assertEquals("Rainy Night Drive", parsed.label)
        assertEquals(SteerSource.AI_TEXT, parsed.source)
        assertEquals(-1f, parsed.energyDelta, 0.001f)
        assertEquals(0.45f, parsed.noveltyBias, 0.001f)
        assertEquals(2.0f, parsed.markovWeightMultiplier, 0.001f)
        assertEquals(0.02f, parsed.diversityPenalty, 0.001f)
        assertEquals("punjabi", parsed.languageFilter)
        assertEquals(listOf("lofi", "night", "rain"), parsed.includeKeywords)
        assertEquals(listOf("screamo"), parsed.excludeKeywords)
        assertEquals("punjabi lofi night drive", parsed.searchQueryHint)
    }

    @Test
    fun `parseAiJson rejects latin languageFilter and invalid json`() {
        val latinJson = """{"label":"Latin Mix","languageFilter":"latin"}"""
        val parsed = AiSteerTranslator.parseAiJson(latinJson, "latin mix")
        assertNotNull(parsed)
        assertNull(parsed!!.languageFilter)

        assertNull(AiSteerTranslator.parseAiJson("not json at all", "test"))
    }

    @Test
    fun `localFallback maps energy chill language and handles unmatched input`() {
        val workout = AiSteerTranslator.localFallback("gym workout punjabi")
        assertEquals(SteerSource.LOCAL_PARSE, workout.source)
        assertEquals(0.75f, workout.energyDelta, 0.001f)
        assertEquals("punjabi", workout.languageFilter)

        val chill = AiSteerTranslator.localFallback("chill rainy night")
        assertEquals(-0.75f, chill.energyDelta, 0.001f)

        val unmatched = AiSteerTranslator.localFallback("???")
        assertTrue(unmatched.isNeutral)
    }
}
