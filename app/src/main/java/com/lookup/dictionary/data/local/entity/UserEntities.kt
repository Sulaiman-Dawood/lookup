package com.lookup.dictionary.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.lookup.dictionary.domain.model.BookmarkItem
import com.lookup.dictionary.domain.model.HistoryItem

@Entity(tableName = "history_entries")
data class HistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "normalized_word")
    val normalizedWord: String,
    @ColumnInfo(name = "display_word")
    val displayWord: String,
    @ColumnInfo(name = "preview_arabic")
    val previewArabic: String,
    @ColumnInfo(name = "preview_english")
    val previewEnglish: String,
    @ColumnInfo(name = "last_looked_up_at")
    val lastLookedUpAt: Long,
    @ColumnInfo(name = "lookup_count")
    val lookupCount: Int = 1
) {
    fun toDomain(): HistoryItem = HistoryItem(
        normalizedWord = normalizedWord,
        displayWord = displayWord,
        previewArabic = previewArabic,
        previewEnglish = previewEnglish,
        lastLookedUpAt = lastLookedUpAt,
        lookupCount = lookupCount
    )
}

@Entity(tableName = "bookmark_entries")
data class BookmarkEntity(
    @PrimaryKey
    @ColumnInfo(name = "normalized_word")
    val normalizedWord: String,
    @ColumnInfo(name = "display_word")
    val displayWord: String,
    @ColumnInfo(name = "phonetic")
    val phonetic: String?,
    @ColumnInfo(name = "part_of_speech")
    val partOfSpeech: String,
    @ColumnInfo(name = "preview_arabic")
    val previewArabic: String,
    @ColumnInfo(name = "preview_english")
    val previewEnglish: String,
    @ColumnInfo(name = "saved_at")
    val savedAt: Long
) {
    fun toDomain(): BookmarkItem = BookmarkItem(
        normalizedWord = normalizedWord,
        displayWord = displayWord,
        phonetic = phonetic,
        partOfSpeech = partOfSpeech,
        previewArabic = previewArabic,
        previewEnglish = previewEnglish,
        savedAt = savedAt
    )
}
