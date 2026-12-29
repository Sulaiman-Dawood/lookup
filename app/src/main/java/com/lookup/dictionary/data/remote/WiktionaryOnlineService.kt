package com.lookup.dictionary.data.remote

import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.ExampleSentence
import com.lookup.dictionary.domain.util.TextSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Official Wikimedia Wiktionary REST API client (`/api/rest_v1/page/definition/{term}`).
 * Zero external dependencies — uses HttpURLConnection + Android's org.json.
 */
class WiktionaryOnlineService {

    suspend fun lookup(query: String): List<DictionaryEntry> = withContext(Dispatchers.IO) {
        val cleaned = TextSanitizer.sanitizeSelection(query)
        if (cleaned.isEmpty()) return@withContext emptyList()

        val isArabic = TextSanitizer.containsArabic(cleaned)

        // 1. Try en.wiktionary.org (covers English + Arabic + all major languages with English glosses)
        val enBody = fetchDefinitionJson("en", cleaned)
            ?: if (cleaned != cleaned.lowercase()) fetchDefinitionJson("en", cleaned.lowercase()) else null

        val enEntries = enBody?.let {
            parseWiktionaryRestJson(it, cleaned, preferArabic = isArabic)
        }.orEmpty()

        if (enEntries.isNotEmpty()) return@withContext enEntries

        // 2. If query is Arabic and not on en.wiktionary.org, try ar.wiktionary.org
        if (isArabic) {
            val arBody = fetchDefinitionJson("ar", cleaned)
            if (arBody != null) {
                return@withContext parseWiktionaryRestJson(arBody, cleaned, preferArabic = true)
            }
        }

        emptyList()
    }

    internal fun parseWiktionaryRestJson(
        json: String,
        headword: String,
        preferArabic: Boolean = false
    ): List<DictionaryEntry> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val normalized = TextSanitizer.normalizeForIndex(headword)

        val preferredKeys = if (preferArabic) listOf("ar", "en") else listOf("en", "ar")
        val orderedKeys = LinkedHashSet<String>()
        for (k in preferredKeys) {
            if (root.has(k)) orderedKeys.add(k)
        }
        if (orderedKeys.isEmpty()) {
            val keys = root.keys()
            while (keys.hasNext()) {
                orderedKeys.add(keys.next())
            }
        }

        val entries = mutableListOf<DictionaryEntry>()
        for (langKey in orderedKeys) {
            val sections = root.optJSONArray(langKey) ?: continue
            for (i in 0 until sections.length()) {
                val section = sections.optJSONObject(i) ?: continue
                val pos = section.optString("partOfSpeech").trim().ifEmpty { "general" }
                val langLabel = section.optString("language").trim().takeIf {
                    it.isNotEmpty() && !it.equals("English", ignoreCase = true)
                }
                val defsArr = section.optJSONArray("definitions") ?: continue

                val definitions = mutableListOf<DefinitionGroup>()
                val examples = mutableListOf<ExampleSentence>()

                for (j in 0 until minOf(defsArr.length(), 6)) {
                    val defObj = defsArr.optJSONObject(j) ?: continue
                    val rawDef = defObj.optString("definition").trim()
                    val cleanDef = stripHtml(rawDef)
                    if (cleanDef.isEmpty()) continue

                    if (TextSanitizer.containsArabic(cleanDef)) {
                        definitions.add(DefinitionGroup(context = langLabel, english = "", arabic = cleanDef))
                    } else {
                        definitions.add(DefinitionGroup(context = langLabel, english = cleanDef, arabic = ""))
                    }

                    val exArr = defObj.optJSONArray("examples")
                    if (exArr != null && examples.size < 2) {
                        extractExamples(exArr, examples)
                    }
                }

                if (definitions.isNotEmpty()) {
                    entries.add(
                        DictionaryEntry(
                            packId = WIKTIONARY_CACHE_PACK_ID,
                            word = headword,
                            normalizedWord = normalized,
                            phonetic = null,
                            partOfSpeech = pos,
                            definitions = definitions,
                            examples = examples
                        )
                    )
                }
            }
            // Stop after the primary matching language section so entries stay focused
            if (entries.isNotEmpty()) break
        }

        return entries
    }

    private fun extractExamples(exArr: JSONArray, out: MutableList<ExampleSentence>) {
        for (k in 0 until exArr.length()) {
            if (out.size >= 2) break
            val item = exArr.opt(k)
            val raw = when (item) {
                is String -> item
                is JSONObject -> item.optString("example", item.optString("text", ""))
                else -> ""
            }
            val clean = stripHtml(raw)
            if (clean.isNotEmpty()) {
                out.add(ExampleSentence(english = clean))
            }
        }
    }

    internal fun stripHtml(html: String): String {
        if (html.isBlank()) return ""
        return html
            .replace(STYLE_BLOCK_REGEX, " ")
            .replace(SCRIPT_BLOCK_REGEX, " ")
            .replace(MW_CSS_REGEX, " ")
            .replace(BLOCK_TAG_REGEX, " ")
            .replace(HTML_TAG_REGEX, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(WHITESPACE_REGEX, " ")
            .replace(SPACE_BEFORE_PUNCT_REGEX, "$1")
            .replace(SPACE_AFTER_OPEN_REGEX, "$1")
            .trim()
    }

    private fun fetchDefinitionJson(langSubdomain: String, term: String): String? {
        val encoded = URLEncoder.encode(term.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val urlString = "https://$langSubdomain.wiktionary.org/api/rest_v1/page/definition/$encoded?redirect=true"
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "LookUpDictionaryApp/1.0 (Android Wiktionary Lookup)")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val WIKTIONARY_CACHE_PACK_ID = "wiktionary_cache_v1"
        private val STYLE_BLOCK_REGEX = Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val SCRIPT_BLOCK_REGEX = Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val MW_CSS_REGEX = Regex("\\.mw-parser-output[^{]*\\{[^}]*\\}", RegexOption.IGNORE_CASE)
        private val BLOCK_TAG_REGEX = Regex("</?(?:br|p|div|li|ol|ul|dl|dt|dd)[^>]*>", RegexOption.IGNORE_CASE)
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([.,;:!?])")
        private val SPACE_AFTER_OPEN_REGEX = Regex("([(\\[])\\s+")
    }
}
