package com.lookup.dictionary.data.remote

import android.util.LruCache
import androidx.compose.runtime.Immutable
import com.lookup.dictionary.domain.util.TextSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Immutable
data class TranslateLanguage(
    val code: String,
    val name: String,
    val isRtl: Boolean = false
)

@Immutable
data class TranslationResult(
    val translatedWord: String,
    val alternateTranslations: List<String> = emptyList(),
    val translatedDefinitions: List<String> = emptyList(),
    val targetLangName: String
) {
    fun toDisplayText(): String = buildString {
        if (translatedWord.isNotBlank()) {
            append(translatedWord.trim())
        }
        if (alternateTranslations.isNotEmpty()) {
            val extras = alternateTranslations
                .filterNot { it.equals(translatedWord, ignoreCase = true) }
                .take(4)
            if (extras.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(extras.joinToString(", "))
            }
        }
        if (translatedDefinitions.isNotEmpty()) {
            if (isNotEmpty()) append("\n\n")
            translatedDefinitions.forEachIndexed { index, def ->
                if (index > 0) append("\n")
                if (translatedDefinitions.size > 1) {
                    append("${index + 1}. ")
                }
                append(def.trim())
            }
        }
    }.trim()
}

object TranslateLanguages {
    val all: List<TranslateLanguage> = listOf(
        TranslateLanguage("ar", "Arabic", isRtl = true),
        TranslateLanguage("en", "English"),
        TranslateLanguage("fr", "French"),
        TranslateLanguage("es", "Spanish"),
        TranslateLanguage("de", "German"),
        TranslateLanguage("tr", "Turkish"),
        TranslateLanguage("it", "Italian"),
        TranslateLanguage("pt", "Portuguese"),
        TranslateLanguage("ru", "Russian"),
        TranslateLanguage("zh-CN", "Chinese"),
        TranslateLanguage("ja", "Japanese"),
        TranslateLanguage("ko", "Korean"),
        TranslateLanguage("hi", "Hindi"),
        TranslateLanguage("nl", "Dutch"),
        TranslateLanguage("el", "Greek"),
        TranslateLanguage("sv", "Swedish")
    )

    fun byCode(code: String): TranslateLanguage {
        return all.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: all.first()
    }
}

/**
 * Reliable on-demand translation client:
 * - Primary: Google Translate public endpoint (`translate.googleapis.com`) with `sl=auto`,
 *   full multi-sentence translation (`dt=t`) and dictionary alternates (`dt=bd`).
 * - Fallback: MyMemory API with warning filtering and HTML entity decoding.
 * - Cached in memory so toggling or re-opening is instant.
 */
class TranslationService {

    private val entryCache = LruCache<String, TranslationResult>(100)

    suspend fun translateEntry(
        word: String,
        definitions: List<String>,
        targetLangCode: String
    ): TranslationResult? = withContext(Dispatchers.IO) {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return@withContext null

        val effectiveTarget = resolveTargetCode(cleanWord, targetLangCode)
        val langName = TranslateLanguages.byCode(effectiveTarget).name
        val cleanDefs = definitions
            .map { cleanForTranslation(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)

        val cacheKey = "$effectiveTarget|${cleanWord.lowercase()}|${cleanDefs.hashCode()}"
        entryCache.get(cacheKey)?.let { return@withContext it }

        val result = coroutineScope {
            val wordDeferred = async { translateWithAlternates(cleanWord, effectiveTarget) }
            val defsDeferred = async {
                if (cleanDefs.isEmpty()) {
                    emptyList()
                } else {
                    translateBatch(cleanDefs, effectiveTarget)
                }
            }

            val wordPair = wordDeferred.await()
            val translatedDefs = defsDeferred.await()
            val translatedWord = wordPair?.first.orEmpty()
            val alternates = wordPair?.second.orEmpty()

            if (translatedWord.isBlank() && translatedDefs.isEmpty()) {
                null
            } else {
                TranslationResult(
                    translatedWord = translatedWord,
                    alternateTranslations = alternates,
                    translatedDefinitions = translatedDefs,
                    targetLangName = langName
                )
            }
        }

        if (result != null) {
            entryCache.put(cacheKey, result)
        }
        result
    }

    suspend fun translate(text: String, targetLangCode: String): String? = withContext(Dispatchers.IO) {
        val cleaned = cleanForTranslation(text)
        if (cleaned.isEmpty()) return@withContext null
        val effectiveTarget = resolveTargetCode(cleaned, targetLangCode)
        translateWithAlternates(cleaned, effectiveTarget)?.first
    }

    private fun resolveTargetCode(text: String, requestedTarget: String): String {
        val sourceLang = if (TextSanitizer.containsArabic(text)) "ar" else "en"
        return if (sourceLang.equals(requestedTarget, ignoreCase = true)) {
            if (sourceLang == "ar") "en" else "ar"
        } else {
            requestedTarget
        }
    }

    private fun cleanForTranslation(text: String): String {
        return text
            .replace(MW_CSS_REGEX, "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun translateBatch(lines: List<String>, targetLang: String): List<String> {
        if (lines.isEmpty()) return emptyList()
        val joined = lines.joinToString("\n")
        val google = fetchGoogleTranslate(joined, targetLang, includeDictionary = false)
        if (google != null && google.first.isNotBlank()) {
            val split = google.first
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (split.isNotEmpty()) return split
        }
        // Fallback: translate first 2 definitions via MyMemory if Google endpoint failed
        return lines.take(2).mapNotNull { line ->
            fetchMyMemoryTranslate(line, targetLang)
        }
    }

    private fun translateWithAlternates(
        text: String,
        targetLang: String
    ): Pair<String, List<String>>? {
        val google = fetchGoogleTranslate(text, targetLang, includeDictionary = true)
        if (google != null && google.first.isNotBlank()) {
            return google
        }
        val fallback = fetchMyMemoryTranslate(text, targetLang)
        return fallback?.let { it to emptyList() }
    }

    private fun fetchGoogleTranslate(
        text: String,
        targetLang: String,
        includeDictionary: Boolean
    ): Pair<String, List<String>>? {
        val encoded = URLEncoder.encode(text.take(1500), "UTF-8")
        val dtParams = if (includeDictionary) "&dt=t&dt=bd" else "&dt=t"
        val urlString = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLang$dtParams&q=$encoded"
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 7_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android) LookUpDictionary/1.0")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
            parseGoogleTranslateJson(body)
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseGoogleTranslateJson(json: String): Pair<String, List<String>>? {
        val root = runCatching { JSONArray(json) }.getOrNull() ?: return null
        val segments = root.optJSONArray(0) ?: return null

        val sb = StringBuilder()
        for (i in 0 until segments.length()) {
            val seg = segments.optJSONArray(i) ?: continue
            val piece = seg.optString(0)
            if (!piece.isNullOrEmpty() && piece != "null") {
                sb.append(piece)
            }
        }
        val mainText = decodeHtmlEntities(sb.toString().trim())

        val alternates = LinkedHashSet<String>()
        val dictArr = root.optJSONArray(1)
        if (dictArr != null) {
            for (i in 0 until dictArr.length()) {
                val posBlock = dictArr.optJSONArray(i) ?: continue
                val terms = posBlock.optJSONArray(1) ?: continue
                for (j in 0 until minOf(terms.length(), 4)) {
                    val term = decodeHtmlEntities(terms.optString(j).trim())
                    if (term.isNotBlank() && !term.equals(mainText, ignoreCase = true)) {
                        alternates.add(term)
                    }
                }
            }
        }

        return if (mainText.isNotBlank()) {
            mainText to alternates.toList()
        } else {
            null
        }
    }

    private fun fetchMyMemoryTranslate(text: String, targetLang: String): String? {
        val sourceLang = if (TextSanitizer.containsArabic(text)) "ar" else "en"
        val encoded = URLEncoder.encode(text.take(450), "UTF-8")
        val urlString = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$sourceLang|$targetLang"

        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 7_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "LookUpDictionaryApp/1.0")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
            parseMyMemoryJson(body, text)
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseMyMemoryJson(json: String, original: String): String? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val translated = decodeHtmlEntities(
            root.optJSONObject("responseData")
                ?.optString("translatedText")
                ?.trim()
                .orEmpty()
        )
        if (translated.isNotBlank() &&
            !isMyMemoryWarning(translated) &&
            !translated.equals(original, ignoreCase = true)
        ) {
            return translated
        }
        val matches = root.optJSONArray("matches")
        if (matches != null) {
            for (i in 0 until matches.length()) {
                val candidate = decodeHtmlEntities(
                    matches.optJSONObject(i)?.optString("translation")?.trim().orEmpty()
                )
                if (candidate.isNotBlank() &&
                    !isMyMemoryWarning(candidate) &&
                    !candidate.equals(original, ignoreCase = true)
                ) {
                    return candidate
                }
            }
        }
        return translated.takeIf { it.isNotBlank() && !isMyMemoryWarning(it) }
    }

    private fun isMyMemoryWarning(text: String): Boolean {
        return text.startsWith("MYMEMORY WARNING", ignoreCase = true) ||
            text.contains("QUERY LENGTH LIMIT", ignoreCase = true)
    }

    private fun decodeHtmlEntities(input: String): String {
        if ('&' !in input) return input
        return input
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    companion object {
        private val MW_CSS_REGEX = Regex("\\.mw-parser-output[^{]*\\{[^}]*\\}", RegexOption.IGNORE_CASE)
    }
}
