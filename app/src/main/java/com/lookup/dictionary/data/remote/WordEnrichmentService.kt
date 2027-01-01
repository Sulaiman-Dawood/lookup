package com.lookup.dictionary.data.remote

import android.util.LruCache
import androidx.compose.runtime.Immutable
import com.lookup.dictionary.domain.util.TextSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Immutable
data class PronunciationInfo(
    val phonetic: String? = null,
    val audioUrl: String? = null
)

@Immutable
data class ThesaurusResult(
    val word: String,
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = synonyms.isEmpty() && antonyms.isEmpty()
}

/**
 * Provides on-demand Pronunciation (IPA + real audio URL) and Thesaurus (Synonyms & Antonyms)
 * using Free Dictionary API (`api.dictionaryapi.dev`) and Datamuse (`api.datamuse.com`).
 * Results are cached in memory so repeat lookups are instantaneous.
 */
class WordEnrichmentService {

    private val pronunciationCache = LruCache<String, PronunciationInfo>(150)
    private val thesaurusCache = LruCache<String, ThesaurusResult>(150)
    private val dictApiSynonymsCache = LruCache<String, Pair<List<String>, List<String>>>(150)

    /**
     * Fetches IPA phonetic transcription and audio pronunciation URL for English words.
     */
    suspend fun fetchPronunciation(word: String): PronunciationInfo = withContext(Dispatchers.IO) {
        val cleaned = word.trim().lowercase()
        if (cleaned.isEmpty() || TextSanitizer.containsArabic(cleaned) || ' ' in cleaned) {
            return@withContext PronunciationInfo()
        }
        pronunciationCache.get(cleaned)?.let { return@withContext it }

        val json = fetchUrl("https://api.dictionaryapi.dev/api/v2/entries/en/${encodeSegment(cleaned)}")
        val parsed = json?.let { parseDictionaryApiJson(it) }
        val info = PronunciationInfo(
            phonetic = parsed?.phonetic,
            audioUrl = parsed?.audioUrl
        )
        pronunciationCache.put(cleaned, info)
        if (parsed != null && (parsed.synonyms.isNotEmpty() || parsed.antonyms.isNotEmpty())) {
            dictApiSynonymsCache.put(cleaned, parsed.synonyms to parsed.antonyms)
        }
        info
    }

    /**
     * Fetches rich Synonyms & Antonyms by merging local synonyms, Free Dictionary API, and Datamuse.
     */
    suspend fun fetchThesaurus(
        word: String,
        localSynonyms: List<String> = emptyList()
    ): ThesaurusResult = withContext(Dispatchers.IO) {
        val cleaned = word.trim().lowercase()
        if (cleaned.isEmpty()) return@withContext ThesaurusResult(word = word)

        thesaurusCache.get(cleaned)?.let { cached ->
            if (localSynonyms.isEmpty()) return@withContext cached
            val mergedSyns = (localSynonyms + cached.synonyms).distinctBy { it.lowercase() }.take(20)
            return@withContext cached.copy(synonyms = mergedSyns)
        }

        if (TextSanitizer.containsArabic(cleaned)) {
            val result = ThesaurusResult(
                word = word,
                synonyms = localSynonyms.distinctBy { it.lowercase() }.take(20)
            )
            return@withContext result
        }

        val result = coroutineScope {
            val dictDeferred = async {
                dictApiSynonymsCache.get(cleaned) ?: run {
                    val json = fetchUrl("https://api.dictionaryapi.dev/api/v2/entries/en/${encodeSegment(cleaned)}")
                    val parsed = json?.let { parseDictionaryApiJson(it) }
                    if (parsed != null) {
                        if (pronunciationCache.get(cleaned) == null) {
                            pronunciationCache.put(cleaned, PronunciationInfo(parsed.phonetic, parsed.audioUrl))
                        }
                        val pair = parsed.synonyms to parsed.antonyms
                        dictApiSynonymsCache.put(cleaned, pair)
                        pair
                    } else {
                        emptyList<String>() to emptyList<String>()
                    }
                }
            }
            val datamuseSynDeferred = async {
                val encoded = URLEncoder.encode(cleaned, "UTF-8")
                val synJson = fetchUrl("https://api.datamuse.com/words?rel_syn=$encoded&max=16")
                val syns = synJson?.let { parseDatamuseWords(it) }.orEmpty()
                if (syns.size >= 4) {
                    syns
                } else {
                    val mlJson = fetchUrl("https://api.datamuse.com/words?ml=$encoded&max=12")
                    val ml = mlJson?.let { parseDatamuseWords(it) }.orEmpty()
                    (syns + ml).distinctBy { it.lowercase() }
                }
            }
            val datamuseAntDeferred = async {
                val encoded = URLEncoder.encode(cleaned, "UTF-8")
                val antJson = fetchUrl("https://api.datamuse.com/words?rel_ant=$encoded&max=12")
                antJson?.let { parseDatamuseWords(it) }.orEmpty()
            }

            val (dictSyns, dictAnts) = dictDeferred.await()
            val dmSyns = datamuseSynDeferred.await()
            val dmAnts = datamuseAntDeferred.await()

            val allSynonyms = (localSynonyms + dictSyns + dmSyns)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(cleaned, ignoreCase = true) }
                .distinctBy { it.lowercase() }
                .take(20)

            val allAntonyms = (dictAnts + dmAnts)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(cleaned, ignoreCase = true) }
                .distinctBy { it.lowercase() }
                .take(14)

            ThesaurusResult(
                word = word,
                synonyms = allSynonyms,
                antonyms = allAntonyms
            )
        }

        if (!result.isEmpty) {
            thesaurusCache.put(cleaned, result)
        }
        result
    }

    internal data class ParsedDictApi(
        val phonetic: String?,
        val audioUrl: String?,
        val synonyms: List<String>,
        val antonyms: List<String>
    )

    internal fun parseDictionaryApiJson(json: String): ParsedDictApi? {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return null
        if (arr.length() == 0) return null

        var bestPhonetic: String? = null
        var bestAudio: String? = null
        val synonyms = LinkedHashSet<String>()
        val antonyms = LinkedHashSet<String>()

        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            if (bestPhonetic.isNullOrBlank()) {
                bestPhonetic = entry.optString("phonetic").trim().takeIf { it.isNotBlank() }
            }
            val phonetics = entry.optJSONArray("phonetics")
            if (phonetics != null) {
                for (j in 0 until phonetics.length()) {
                    val p = phonetics.optJSONObject(j) ?: continue
                    val text = p.optString("text").trim()
                    val audio = p.optString("audio").trim()
                    if (bestPhonetic.isNullOrBlank() && text.isNotBlank()) {
                        bestPhonetic = text
                    }
                    if (audio.isNotBlank()) {
                        val normalizedAudio = if (audio.startsWith("//")) "https:$audio" else audio
                        // Prefer US or UK audio if available
                        if (bestAudio == null || normalizedAudio.contains("-us", ignoreCase = true)) {
                            bestAudio = normalizedAudio
                        }
                    }
                }
            }

            val meanings = entry.optJSONArray("meanings")
            if (meanings != null) {
                for (m in 0 until meanings.length()) {
                    val meaning = meanings.optJSONObject(m) ?: continue
                    collectStringArray(meaning.optJSONArray("synonyms"), synonyms)
                    collectStringArray(meaning.optJSONArray("antonyms"), antonyms)
                    val defs = meaning.optJSONArray("definitions")
                    if (defs != null) {
                        for (d in 0 until defs.length()) {
                            val defObj = defs.optJSONObject(d) ?: continue
                            collectStringArray(defObj.optJSONArray("synonyms"), synonyms)
                            collectStringArray(defObj.optJSONArray("antonyms"), antonyms)
                        }
                    }
                }
            }
        }

        return ParsedDictApi(
            phonetic = bestPhonetic,
            audioUrl = bestAudio,
            synonyms = synonyms.toList(),
            antonyms = antonyms.toList()
        )
    }

    internal fun parseDatamuseWords(json: String): List<String> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val word = arr.optJSONObject(i)?.optString("word")?.trim().orEmpty()
            if (word.isNotBlank()) out.add(word)
        }
        return out
    }

    private fun collectStringArray(arr: JSONArray?, out: MutableSet<String>) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val value = arr.optString(i).trim()
            if (value.isNotBlank()) out.add(value)
        }
    }

    private fun encodeSegment(segment: String): String {
        return URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }

    private fun fetchUrl(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_500
                readTimeout = 6_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "LookUpDictionaryApp/1.0")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
