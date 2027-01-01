package com.lookup.dictionary

import com.lookup.dictionary.data.importer.CsvDictionaryImporter
import com.lookup.dictionary.data.importer.ReaderDictImporter
import com.lookup.dictionary.data.importer.StarDictImporter
import com.lookup.dictionary.data.importer.WiktionaryJsonlImporter
import com.lookup.dictionary.data.remote.ReaderDictCatalog
import com.lookup.dictionary.data.remote.WiktionaryOnlineService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class ImporterParsersTest {

    @Test
    fun csvImporter_parsesQuotedBilingualRows() {
        val csv = """
            word,phonetic,part_of_speech,english,arabic,examples,synonyms
            "beacon","/ˈbiː.kən/","noun","A guiding light, signal, or inspiration","منارة؛ شعلة هداية","She was a beacon of clarity.","lighthouse|guide"
        """.trimIndent()

        val payload = CsvDictionaryImporter().parseStream(
            ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)),
            packName = "Test CSV"
        )

        assertEquals(1, payload.entries.size)
        assertEquals("beacon", payload.entries[0].word)
        assertEquals("منارة؛ شعلة هداية", payload.entries[0].definitions[0].arabic)
    }

    @Test
    fun starDictImporter_decodesBinaryIdxAndUtf8DictBytes() {
        val ifo = """
            StarDict's dict ifo file
            version=2.4.2
            bookname=Mini En-Ar StarDict
            wordcount=1
            idxoffsetbits=32
            sametypesequence=m
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val def1 = "قمر؛ جرم سماوي".toByteArray(Charsets.UTF_8)
        val idxOut = ByteArrayOutputStream()
        DataOutputStream(idxOut).use { dos ->
            dos.write("moon".toByteArray(Charsets.UTF_8))
            dos.writeByte(0)
            dos.writeInt(0)
            dos.writeInt(def1.size)
        }

        val payload = StarDictImporter().parseStarDictBytes(
            ifoBytes = ifo,
            idxBytes = idxOut.toByteArray(),
            dictBytes = def1,
            fallbackName = "Fallback"
        )

        assertEquals(1, payload.entries.size)
        assertEquals("moon", payload.entries[0].word)
        assertEquals("قمر؛ جرم سماوي", payload.entries[0].definitions[0].arabic)
    }

    @Test
    fun readerDictCatalog_hasUniqueIdsAndValidEtymologyUrls() {
        val packs = ReaderDictCatalog.packs
        assertTrue("Catalog should include reader.dict packs", packs.size >= 10)
        assertEquals(packs.size, packs.map { it.id }.toSet().size)
        assertTrue(packs.any { it.id == "rd_en" && it.approxSize == "67.8 MB" })
        assertTrue(packs.all {
            it.downloadUrl.startsWith("https://www.reader-dict.com/file/") &&
                !it.downloadUrl.contains("noetym")
        })
    }

    @Test
    fun readerDictImporter_parsesDefinitionsEtymologyAndVariants() {
        val sampleLine = """
            <w><p><a name="ephemeral" /><b>ephemeral</b> /ɪˈfɛm.ə.ɹəl/<br/><br/><b>Adjective</b><ol><li>Lasting for a short period of time.</li></ol><p>From Ancient Greek <i>ephemeros</i>.</p><br/></p><var><variant name="ephemerally"/><variant name="ephemerals"/></var></w>
        """.trimIndent()

        val entry = ReaderDictImporter().parseWordLine(sampleLine)
        assertNotNull(entry)
        assertEquals("ephemeral", entry!!.word)
        assertEquals("/ɪˈfɛm.ə.ɹəl/", entry.phonetic)
        assertEquals("Adjective", entry.partOfSpeech)
        assertEquals(2, entry.definitions.size)
        assertEquals("Lasting for a short period of time.", entry.definitions[0].english)
        assertEquals("Etymology", entry.definitions[1].context)
        assertEquals("From Ancient Greek ephemeros.", entry.definitions[1].english)
        assertEquals(listOf("ephemerally", "ephemerals"), entry.synonyms)
    }

    @Test
    fun wiktionaryOnlineService_parsesRestDefinitionJsonAndStripsHtml() {
        val service = WiktionaryOnlineService()
        val json = """
            {
              "en": [
                {
                  "partOfSpeech": "Adjective",
                  "language": "English",
                  "definitions": [
                    {
                      "definition": "Lasting for a <i>very short</i> period of time.<style>.mw-parser-output .defdate{font-size:smaller}</style> Not <a>concrete</a> : <a>conceptual</a> , <a>ideal</a> .",
                      "examples": ["<b>Ephemeral</b> beauty fades quickly."]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val entries = service.parseWiktionaryRestJson(json, "ephemeral")
        assertEquals(1, entries.size)
        assertEquals("Adjective", entries[0].partOfSpeech)
        assertEquals("Lasting for a very short period of time. Not concrete: conceptual, ideal.", entries[0].definitions[0].english)
        assertEquals("Ephemeral beauty fades quickly.", entries[0].examples[0].english)
    }

    @Test
    fun wiktionaryJsonlImporter_parsesKaikkiLine() {
        val importer = WiktionaryJsonlImporter()
        val line = """
            {"word":"serene","pos":"adj","sounds":[{"ipa":"/səˈɹiːn/"}],"senses":[{"glosses":["Peaceful, calm, and untroubled."],"examples":[{"text":"A serene lake."}],"synonyms":[{"word":"calm"},{"word":"tranquil"}]}]}
        """.trimIndent()

        val entry = importer.parseLine(line)
        assertNotNull(entry)
        assertEquals("serene", entry!!.word)
        assertEquals("adjective", entry.partOfSpeech)
        assertEquals("/səˈɹiːn/", entry.phonetic)
        assertEquals("Peaceful, calm, and untroubled.", entry.definitions[0].english)
        assertEquals("A serene lake.", entry.examples[0].english)
        assertEquals(listOf("calm", "tranquil"), entry.synonyms)

        // Verify redundant form-of / obsolete stubs are filtered out
        val stubLine = """
            {"word":"walked","pos":"verb","senses":[{"glosses":["past tense of walk"],"tags":["form-of"]}]}
        """.trimIndent()
        assertEquals(null, importer.parseLine(stubLine))
    }
}
