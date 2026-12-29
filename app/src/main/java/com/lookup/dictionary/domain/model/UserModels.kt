package com.lookup.dictionary.domain.model

data class HistoryItem(
    val normalizedWord: String,
    val displayWord: String,
    val previewArabic: String,
    val previewEnglish: String,
    val lastLookedUpAt: Long,
    val lookupCount: Int
)

data class BookmarkItem(
    val normalizedWord: String,
    val displayWord: String,
    val phonetic: String?,
    val partOfSpeech: String,
    val previewArabic: String,
    val previewEnglish: String,
    val savedAt: Long
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}
