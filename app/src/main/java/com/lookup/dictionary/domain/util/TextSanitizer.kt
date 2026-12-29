package com.lookup.dictionary.domain.util

import java.util.Locale

/**
 * Fast, allocation-conscious text normalization and lightweight English lemma
 * generation for PROCESS_TEXT selections and bilingual Arabic/English indexing.
 */
object TextSanitizer {

    private val leadingTrailingNoise = Regex(
        "^[\\p{Punct}\\p{Z}\\p{C}«»“”‘’\"'،؛؟…•·–—\\-\\[\\](){}<>]+|[\\p{Punct}\\p{Z}\\p{C}«»“”‘’\"'،؛؟…•·–—\\-\\[\\](){}<>]+\$"
    )
    private val multiWhitespace = Regex("\\s+")
    private val arabicDiacritics = Regex("[\u064B-\u065F\u0670\u06D6-\u06ED\u0640]")
    private val ftsTokenSplit = Regex("[^\\p{L}\\p{N}]+")

    /**
     * Extracts and cleans a raw text selection from Android PROCESS_TEXT or search input.
     */
    fun sanitizeSelection(raw: CharSequence?): String {
        if (raw.isNullOrBlank()) return ""
        val singleLine = raw.toString()
            .replace('\u00A0', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
            .trim()
            .replace(multiWhitespace, " ")

        var cleaned = leadingTrailingNoise.replace(singleLine, "").trim()

        // Strip trailing English possessive ('s or ’s)
        if (cleaned.length > 2 && (cleaned.endsWith("'s", ignoreCase = true) || cleaned.endsWith("’s", ignoreCase = true))) {
            cleaned = cleaned.dropLast(2)
        }

        // Guard against users accidentally selecting a whole paragraph
        if (cleaned.length > 64) {
            val words = cleaned.split(' ').filter { it.isNotBlank() }
            cleaned = words.take(3).joinToString(" ").take(64)
        }

        return leadingTrailingNoise.replace(cleaned, "").trim()
    }

    /**
     * Produces a canonical index/lookup key supporting both English and Arabic.
     */
    fun normalizeForIndex(text: String): String {
        val cleaned = sanitizeSelection(text)
        if (cleaned.isEmpty()) return ""
        val lowered = cleaned.lowercase(Locale.ROOT)
        return normalizeArabic(lowered)
    }

    /**
     * Strips Arabic tashkeel/tatweel and unifies common Alef/Alif-Maqsura forms
     * so Arabic searches match with or without vowel marks.
     */
    fun normalizeArabic(input: String): String {
        if (input.none { it in '\u0600'..'\u06FF' }) return input
        val noDiacritics = arabicDiacritics.replace(input, "")
        val sb = StringBuilder(noDiacritics.length)
        for (ch in noDiacritics) {
            sb.append(
                when (ch) {
                    '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627' // آ أ إ ٱ -> ا
                    '\u0649' -> '\u064A' // ى -> ي
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /**
     * Returns true if text contains predominantly Arabic script characters.
     */
    fun containsArabic(text: String): Boolean {
        return text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' }
    }

    /**
     * Generates lightweight candidate base forms when an inflected English word
     * (e.g. "algorithms", "running", "studied", "resiliently") has no exact entry.
     */
    fun candidateRoots(normalized: String): List<String> {
        if (normalized.length < 4 || containsArabic(normalized) || ' ' in normalized) {
            return emptyList()
        }
        val candidates = LinkedHashSet<String>()

        if (normalized.endsWith("ies") && normalized.length > 4) {
            candidates.add(normalized.dropLast(3) + "y")
        }
        if (normalized.endsWith("ied") && normalized.length > 4) {
            candidates.add(normalized.dropLast(3) + "y")
        }
        if (normalized.endsWith("es") && normalized.length > 4) {
            candidates.add(normalized.dropLast(2))
            candidates.add(normalized.dropLast(1))
        }
        if (normalized.endsWith("s") && !normalized.endsWith("ss") && normalized.length > 3) {
            candidates.add(normalized.dropLast(1))
        }
        if (normalized.endsWith("ing") && normalized.length > 5) {
            val stem = normalized.dropLast(3)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.length >= 2 && stem[stem.length - 1] == stem[stem.length - 2]) {
                candidates.add(stem.dropLast(1))
            }
        }
        if (normalized.endsWith("ed") && normalized.length > 4) {
            val stem = normalized.dropLast(2)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.length >= 2 && stem[stem.length - 1] == stem[stem.length - 2]) {
                candidates.add(stem.dropLast(1))
            }
        }
        if (normalized.endsWith("ly") && normalized.length > 4) {
            val stem = normalized.dropLast(2)
            candidates.add(stem)
            if (stem.endsWith("i")) {
                candidates.add(stem.dropLast(1) + "y")
            }
        }
        if (normalized.endsWith("er") && normalized.length > 4) {
            val stem = normalized.dropLast(2)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.endsWith("i")) {
                candidates.add(stem.dropLast(1) + "y")
            }
        }
        if (normalized.endsWith("est") && normalized.length > 5) {
            val stem = normalized.dropLast(3)
            candidates.add(stem)
            candidates.add(stem + "e")
            if (stem.endsWith("i")) {
                candidates.add(stem.dropLast(1) + "y")
            }
        }

        candidates.remove(normalized)
        return candidates.filter { it.length >= 2 }
    }

    /**
     * Safely converts arbitrary user input into an FTS5/FTS4 prefix query.
     * Prevents syntax injection from quotes, wildcards, or boolean operators.
     */
    fun buildFtsMatchQuery(rawQuery: String): String {
        val normalized = normalizeArabic(rawQuery.lowercase(Locale.ROOT))
        val tokens = ftsTokenSplit.split(normalized)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(5)

        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" ") { token -> "\"$token\"*" }
    }
}
