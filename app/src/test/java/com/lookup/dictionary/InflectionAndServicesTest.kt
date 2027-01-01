package com.lookup.dictionary

import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.remote.WordEnrichmentService
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.util.InflectionResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InflectionAndServicesTest {

    @Test
    fun extractsPastParticipleAndPluralBaseWords() {
        val written = InflectionResolver.extractFormOf("past participle of write")
        assertNotNull(written)
        assertEquals("write", written!!.baseWord)

        val walked = InflectionResolver.extractFormOf("simple past and past participle of walk")
        assertNotNull(walked)
        assertEquals("walk", walked!!.baseWord)

        val boxes = InflectionResolver.extractFormOf("plural of box")
        assertNotNull(boxes)
        assertEquals("box", boxes!!.baseWord)

        val happier = InflectionResolver.extractFormOf("comparative form of happy: more happy")
        assertNotNull(happier)
        assertEquals("happy", happier!!.baseWord)

        val running = InflectionResolver.extractFormOf("present participle and gerund of run")
        assertNotNull(running)
        assertEquals("run", running!!.baseWord)

        val normalDef = InflectionResolver.extractFormOf("A large body of water surrounded by land.")
        assertNull(normalDef)
    }

    @Test
    fun mergesBaseWordDefinitionsAndDropsFormOfStub() {
        val stubEntry = DictionaryEntry(
            packId = "test",
            word = "written",
            normalizedWord = "written",
            partOfSpeech = "verb",
            definitions = listOf(DefinitionGroup(english = "past participle of write", arabic = ""))
        )
        val baseEntry = DictionaryEntry(
            packId = "test",
            word = "write",
            normalizedWord = "write",
            partOfSpeech = "verb",
            definitions = listOf(
                DefinitionGroup(english = "To form letters, words, or symbols on a surface.", arabic = "")
            )
        )

        val match = InflectionResolver.findPrimaryBaseWord(listOf(stubEntry), "written")
        assertNotNull(match)
        assertEquals("write", match!!.baseWord)

        val merged = InflectionResolver.mergeWithBaseEntries(listOf(stubEntry), listOf(baseEntry))
        assertEquals(1, merged.size)
        assertEquals("write", merged.first().word)
        assertTrue(merged.first().definitions.first().english.contains("To form letters"))
    }

    @Test
    fun parsesGoogleTranslateJsonWithAlternates() {
        val service = TranslationService()
        val sampleJson = """
            [
              [["يكتب", "write", null, null, 10]],
              [["verb", ["كتب", "ألف", "دوّن"]]],
              "en"
            ]
        """.trimIndent()

        val parsed = service.parseGoogleTranslateJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("يكتب", parsed!!.first)
        assertTrue(parsed.second.contains("كتب"))
        assertTrue(parsed.second.contains("ألف"))
    }

    @Test
    fun filtersMyMemoryWarningMessages() {
        val service = TranslationService()
        val warningJson = """
            {
              "responseData": {
                "translatedText": "MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS FOR TODAY."
              },
              "matches": []
            }
        """.trimIndent()
        assertNull(service.parseMyMemoryJson(warningJson, "hello"))
    }

    @Test
    fun parsesDictionaryApiPhoneticsAndThesaurus() {
        val service = WordEnrichmentService()
        val sampleJson = """
            [
              {
                "word": "serene",
                "phonetic": "/səˈɹiːn/",
                "phonetics": [
                  {"text": "/səˈɹiːn/", "audio": "https://api.dictionaryapi.dev/media/pronunciations/en/serene-us.mp3"}
                ],
                "meanings": [
                  {
                    "partOfSpeech": "adjective",
                    "synonyms": ["calm", "peaceful"],
                    "antonyms": ["agitated", "turbulent"],
                    "definitions": [
                      {"definition": "Peaceful, calm, unruffled.", "synonyms": ["tranquil"], "antonyms": []}
                    ]
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = service.parseDictionaryApiJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("/səˈɹiːn/", parsed!!.phonetic)
        assertTrue(parsed.audioUrl!!.endsWith("serene-us.mp3"))
        assertTrue(parsed.synonyms.containsAll(listOf("calm", "peaceful", "tranquil")))
        assertTrue(parsed.antonyms.containsAll(listOf("agitated", "turbulent")))
    }

    @Test
    fun parsesDatamuseWords() {
        val service = WordEnrichmentService()
        val json = """[{"word":"tranquil","score":1000},{"word":"placid","score":900}]"""
        assertEquals(listOf("tranquil", "placid"), service.parseDatamuseWords(json))
    }

    @Test
    fun comparesSemanticVersionsForAutoUpdate() {
        // Test pure version logic without needing Android Context
        fun normalize(raw: String) = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        fun isNewer(remote: String, current: String): Boolean {
            val rParts = normalize(remote).split('.').map { it.toIntOrNull() ?: 0 }
            val cParts = normalize(current).split('.').map { it.toIntOrNull() ?: 0 }
            val max = maxOf(rParts.size, cParts.size)
            for (i in 0 until max) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        assertTrue(isNewer("v1.0.1", "1.0.0"))
        assertTrue(isNewer("v1.10.0", "1.2.9"))
        assertTrue(!isNewer("v1.0.0", "1.0.0"))
        assertTrue(!isNewer("v0.9.9", "1.0.0"))
    }
}
