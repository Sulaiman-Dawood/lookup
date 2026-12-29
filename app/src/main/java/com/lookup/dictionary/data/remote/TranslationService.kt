package com.lookup.dictionary.data.remote

import com.lookup.dictionary.domain.util.TextSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class TranslateLanguage(
    val code: String,
    val name: String,
    val isRtl: Boolean = false
)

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
 * Lightweight on-demand translation client triggered only when the user taps Translate.
 */
class TranslationService {

    suspend fun translate(text: String, targetLangCode: String): String? = withContext(Dispatchers.IO) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return@withContext null

        val sourceLang = if (TextSanitizer.containsArabic(cleaned)) "ar" else "en"
        val effectiveTarget = if (sourceLang.equals(targetLangCode, ignoreCase = true)) {
            if (sourceLang == "ar") "en" else "ar"
        } else {
            targetLangCode
        }

        val encoded = URLEncoder.encode(cleaned.take(450), "UTF-8")
        val urlString = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$sourceLang|$effectiveTarget"

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "LookUpDictionaryApp/1.0")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val body = BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
            parseTranslationJson(body, cleaned)
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseTranslationJson(json: String, original: String): String? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val translated = root.optJSONObject("responseData")
            ?.optString("translatedText")
            ?.trim()
            .orEmpty()
        if (translated.isNotBlank() && !translated.equals(original, ignoreCase = true)) {
            return translated
        }
        val matches = root.optJSONArray("matches")
        if (matches != null) {
            for (i in 0 until matches.length()) {
                val candidate = matches.optJSONObject(i)?.optString("translation")?.trim().orEmpty()
                if (candidate.isNotBlank() && !candidate.equals(original, ignoreCase = true)) {
                    return candidate
                }
            }
        }
        return translated.takeIf { it.isNotBlank() }
    }
}
