package com.lookup.dictionary.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class HistoryItem(
    val normalizedWord: String,
    val displayWord: String,
    val previewArabic: String,
    val previewEnglish: String,
    val lastLookedUpAt: Long,
    val lookupCount: Int
)

@Immutable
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
