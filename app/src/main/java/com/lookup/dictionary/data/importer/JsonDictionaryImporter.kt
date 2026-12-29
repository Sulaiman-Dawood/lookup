package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Parses LookUp structured JSON packs as well as flat JSON arrays of entries.
 *
 * Supported shapes:
 * 1) { "pack": { "name": "...", "description": "..." }, "entries": [ ... ] }
 * 2) [ { "word": "...", "phonetic": "...", "part_of_speech": "...", "definitions": [...], ... } ]
 */
class JsonDictionaryImporter : DictionaryImporter {

    override val formatName: String = "JSON"
    override val supportedExtensions: Set<String> = setOf(".json")

    override suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload {
        val uri = uris.firstOrNull() ?: error("No JSON file selected")
        val fileName = displayNames.firstOrNull().orEmpty()
        context.contentResolver.openInputStream(uri)?.use { stream ->
            return parseStream(stream, fallbackName = fileName.removeSuffix(".json").ifBlank { "JSON Dictionary" })
        } ?: error("Unable to open selected JSON file")
    }

    fun parseStream(inputStream: InputStream, fallbackName: String): ImportedPackPayload {
        val raw = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { it.readText() }
        return parseString(raw, fallbackName)
    }

    fun parseString(jsonText: String, fallbackName: String): ImportedPackPayload {
        val trimmed = jsonText.trim()
        require(trimmed.isNotEmpty()) { "JSON dictionary file is empty" }

        val root = JSONTokener(trimmed).nextValue()
        val packName: String
        val description: String
        val entriesArray: JSONArray

        when (root) {
            is JSONObject -> {
                val packObj = root.optJSONObject("pack")
                packName = packObj?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: root.optString("name").takeIf { it.isNotBlank() }
                    ?: fallbackName
                description = packObj?.optString("description")?.takeIf { it.isNotBlank() }
                    ?: root.optString("description").takeIf { it.isNotBlank() }
                    ?: "Imported offline JSON dictionary"
                entriesArray = root.optJSONArray("entries")
                    ?: root.optJSONArray("words")
                    ?: error("JSON object must contain an 'entries' array")
            }
            is JSONArray -> {
                packName = fallbackName
                description = "Imported offline JSON dictionary"
                entriesArray = root
            }
            else -> error("Unsupported JSON root structure")
        }

        val entries = ArrayList<RawImportedEntry>(entriesArray.length())
        for (i in 0 until entriesArray.length()) {
            val obj = entriesArray.optJSONObject(i) ?: continue
            val word = obj.optString("word", obj.optString("term", "")).trim()
            if (word.isEmpty()) continue

            val phonetic = obj.optString("phonetic", obj.optString("ipa", "")).trim().takeIf { it.isNotEmpty() }
            val pos = obj.optString("part_of_speech", obj.optString("pos", "general")).trim().ifEmpty { "general" }
            val definitions = parseDefinitions(obj)
            if (definitions.isEmpty()) continue

            val examples = parseExamples(obj.opt("examples"))
            val synonyms = parseStringList(obj.opt("synonyms"))

            entries.add(
                RawImportedEntry(
                    word = word,
                    phonetic = phonetic,
                    partOfSpeech = pos,
                    definitions = definitions,
                    examples = examples,
                    synonyms = synonyms
                )
            )
        }

        require(entries.isNotEmpty()) { "No valid dictionary entries found in JSON" }
        return ImportedPackPayload(
            packName = packName,
            description = description,
            sourceFormat = formatName,
            entries = entries
        )
    }

    private fun parseDefinitions(obj: JSONObject): List<DefinitionGroup> {
        val defsValue = obj.opt("definitions")
        if (defsValue is JSONArray) {
            val result = mutableListOf<DefinitionGroup>()
            for (i in 0 until defsValue.length()) {
                when (val item = defsValue.opt(i)) {
                    is JSONObject -> {
                        val ctx = item.optString("context", item.optString("c", "")).trim().takeIf { it.isNotEmpty() }
                        val en = item.optString("english", item.optString("en", item.optString("meaning", ""))).trim()
                        val ar = item.optString("arabic", item.optString("ar", item.optString("translation", ""))).trim()
                        if (en.isNotEmpty() || ar.isNotEmpty()) {
                            result.add(DefinitionGroup(context = ctx, english = en, arabic = ar))
                        }
                    }
                    is String -> {
                        if (item.isNotBlank()) {
                            result.add(DefinitionGroup(english = item.trim(), arabic = ""))
                        }
                    }
                }
            }
            if (result.isNotEmpty()) return result
        }

        // Support flat schema: { word, english/definition, arabic/translation }
        val en = obj.optString("english", obj.optString("definition", obj.optString("meaning", ""))).trim()
        val ar = obj.optString("arabic", obj.optString("translation", "")).trim()
        return if (en.isNotEmpty() || ar.isNotEmpty()) {
            listOf(DefinitionGroup(english = en, arabic = ar))
        } else {
            emptyList()
        }
    }

    private fun parseExamples(raw: Any?): List<ExampleSentence> {
        if (raw !is JSONArray) return emptyList()
        return buildList(raw.length()) {
            for (i in 0 until raw.length()) {
                when (val item = raw.opt(i)) {
                    is JSONObject -> {
                        val en = item.optString("english", item.optString("en", "")).trim()
                        val ar = item.optString("arabic", item.optString("ar", "")).trim().takeIf { it.isNotEmpty() }
                        if (en.isNotEmpty()) add(ExampleSentence(english = en, arabic = ar))
                    }
                    is String -> if (item.isNotBlank()) add(ExampleSentence(english = item.trim()))
                }
            }
        }
    }

    private fun parseStringList(raw: Any?): List<String> {
        return when (raw) {
            is JSONArray -> buildList(raw.length()) {
                for (i in 0 until raw.length()) {
                    val s = raw.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
            is String -> raw.split(',', ';', '|').map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }
}
