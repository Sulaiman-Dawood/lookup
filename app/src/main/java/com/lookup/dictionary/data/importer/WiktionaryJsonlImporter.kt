package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence
import com.lookup.dictionary.domain.util.TextSanitizer
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream

/**
 * Memory-efficient streaming parser for Kaikki.org Wiktionary `.jsonl` / `.jsonl.gz` files.
 * Streams line-by-line and emits batches so even 500 MB+ Wiktionary packs index with minimal RAM.
 */
class WiktionaryJsonlImporter : DictionaryImporter {

    override val formatName: String = "Wiktionary"
    override val supportedExtensions: Set<String> = setOf(".jsonl", ".jsonl.gz")

    override suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload {
        val uri = uris.firstOrNull() ?: error("No Wiktionary JSONL file selected")
        val fileName = displayNames.firstOrNull().orEmpty()
        val isGzip = fileName.lowercase().endsWith(".gz")
        val packName = fileName
            .removeSuffix(".gz")
            .removeSuffix(".jsonl")
            .ifBlank { "Wiktionary Dictionary" }

        val collected = ArrayList<RawImportedEntry>(1024)
        context.contentResolver.openInputStream(uri)?.use { raw ->
            val stream = if (isGzip) GZIPInputStream(BufferedInputStream(raw, 32 * 1024)) else raw
            streamParseJsonl(stream, batchSize = 1500) { batch ->
                collected.addAll(batch)
            }
        } ?: error("Unable to open selected Wiktionary file")

        require(collected.isNotEmpty()) { "No valid Wiktionary entries found" }
        return ImportedPackPayload(
            packName = packName,
            description = "Offline Wiktionary dictionary",
            sourceFormat = formatName,
            entries = collected
        )
    }

    suspend fun streamParseJsonl(
        inputStream: InputStream,
        batchSize: Int = 2000,
        onProgressEntries: ((Int) -> Unit)? = null,
        onBatch: suspend (List<RawImportedEntry>) -> Unit
    ): Int {
        val batch = ArrayList<RawImportedEntry>(batchSize)
        var totalParsed = 0

        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 64 * 1024).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val entry = parseLine(line) ?: continue
                batch.add(entry)
                totalParsed++
                if (batch.size >= batchSize) {
                    onBatch(batch.toList())
                    batch.clear()
                    onProgressEntries?.invoke(totalParsed)
                }
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
            onProgressEntries?.invoke(totalParsed)
        }

        return totalParsed
    }

    internal fun parseLine(line: String): RawImportedEntry? {
        val obj = runCatching { JSONObject(line) }.getOrNull() ?: return null
        val word = obj.optString("word").trim()
        if (word.isEmpty()) return null

        val pos = expandPos(obj.optString("pos").trim())

        // Extract first IPA pronunciation if present
        var phonetic: String? = null
        val sounds = obj.optJSONArray("sounds")
        if (sounds != null) {
            for (i in 0 until sounds.length()) {
                val ipa = sounds.optJSONObject(i)?.optString("ipa")?.trim()
                if (!ipa.isNullOrBlank()) {
                    phonetic = ipa
                    break
                }
            }
        }

        val senses = obj.optJSONArray("senses") ?: return null
        val definitions = mutableListOf<DefinitionGroup>()
        val examples = mutableListOf<ExampleSentence>()
        val synonyms = LinkedHashSet<String>()

        for (i in 0 until minOf(senses.length(), 5)) {
            val sense = senses.optJSONObject(i) ?: continue
            // Skip redundant inflection/stub/obsolete senses to keep offline storage compact
            if (isUnnecessarySense(sense)) continue
            val glosses = sense.optJSONArray("glosses")
            val gloss = glosses?.optString(0)?.trim().orEmpty()
            if (gloss.isNotEmpty()) {
                if (TextSanitizer.containsArabic(gloss)) {
                    definitions.add(DefinitionGroup(english = "", arabic = gloss))
                } else {
                    definitions.add(DefinitionGroup(english = gloss, arabic = ""))
                }
            }

            if (examples.size < 2) {
                val exArr = sense.optJSONArray("examples")
                if (exArr != null) {
                    for (j in 0 until exArr.length()) {
                        if (examples.size >= 2) break
                        val exText = exArr.optJSONObject(j)?.optString("text")?.trim().orEmpty()
                        if (exText.isNotEmpty()) {
                            examples.add(ExampleSentence(english = exText))
                        }
                    }
                }
            }

            if (synonyms.size < 6) {
                val synArr = sense.optJSONArray("synonyms")
                if (synArr != null) {
                    for (j in 0 until synArr.length()) {
                        if (synonyms.size >= 6) break
                        val synWord = synArr.optJSONObject(j)?.optString("word")?.trim().orEmpty()
                        if (synWord.isNotEmpty()) synonyms.add(synWord)
                    }
                }
            }
        }

        if (definitions.isEmpty()) return null
        return RawImportedEntry(
            word = word,
            phonetic = phonetic,
            partOfSpeech = pos,
            definitions = definitions,
            examples = examples,
            synonyms = synonyms.toList()
        )
    }

    private fun isUnnecessarySense(sense: JSONObject): Boolean {
        val tags = sense.optJSONArray("tags") ?: return false
        for (i in 0 until tags.length()) {
            val tag = tags.optString(i).lowercase()
            if (tag in SKIPPED_TAGS) return true
        }
        return false
    }

    private fun expandPos(raw: String): String {
        return when (raw.lowercase()) {
            "adj" -> "adjective"
            "adv" -> "adverb"
            "prep" -> "preposition"
            "conj" -> "conjunction"
            "pron" -> "pronoun"
            "intj" -> "interjection"
            "det" -> "determiner"
            "num" -> "numeral"
            "" -> "general"
            else -> raw.lowercase()
        }
    }

    companion object {
        private val SKIPPED_TAGS = setOf(
            "form-of",
            "alt-of",
            "misspelling",
            "obsolete",
            "archaic"
        )
    }
}
