package com.lookup.dictionary

import com.lookup.dictionary.data.local.DictionaryCodec
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryCodecTest {

    @Test
    fun roundTripDefinitionsExamplesAndSynonyms() {
        val defs = listOf(
            DefinitionGroup(
                context = "Computer Science",
                english = "A step-by-step procedure.",
                arabic = "خوارزمية؛ خطوات منظمة"
            ),
            DefinitionGroup(
                context = null,
                english = "A formal calculation method.",
                arabic = "طريقة حسابية"
            )
        )
        val encodedDefs = DictionaryCodec.encodeDefinitions(defs)
        assertEquals(defs, DictionaryCodec.decodeDefinitions(encodedDefs))

        val examples = listOf(
            ExampleSentence(
                english = "The algorithm runs locally.",
                arabic = "تعمل الخوارزمية محليًا."
            )
        )
        val encodedEx = DictionaryCodec.encodeExamples(examples)
        assertEquals(examples, DictionaryCodec.decodeExamples(encodedEx))

        val synonyms = listOf("method", "procedure", "formula")
        val encodedSyn = DictionaryCodec.encodeSynonyms(synonyms)
        assertEquals(synonyms, DictionaryCodec.decodeSynonyms(encodedSyn))

        val searchText = DictionaryCodec.buildSearchText(defs, synonyms)
        assertTrue(searchText.contains("خوارزمية"))
        assertTrue(searchText.contains("procedure"))
    }
}
