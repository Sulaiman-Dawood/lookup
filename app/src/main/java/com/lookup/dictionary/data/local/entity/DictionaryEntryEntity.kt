package com.lookup.dictionary.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.lookup.dictionary.data.local.DictionaryCodec
import com.lookup.dictionary.domain.model.DictionaryEntry

@Entity(
    tableName = "dictionary_entries",
    foreignKeys = [
        ForeignKey(
            entity = DictionaryPackEntity::class,
            parentColumns = ["id"],
            childColumns = ["pack_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["normalized_word"]),
        Index(value = ["word"]),
        Index(value = ["pack_id"])
    ]
)
data class DictionaryEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "pack_id")
    val packId: String,
    @ColumnInfo(name = "word")
    val word: String,
    @ColumnInfo(name = "normalized_word")
    val normalizedWord: String,
    @ColumnInfo(name = "phonetic")
    val phonetic: String? = null,
    @ColumnInfo(name = "part_of_speech")
    val partOfSpeech: String,
    @ColumnInfo(name = "definitions_json")
    val definitionsJson: String,
    @ColumnInfo(name = "examples_json")
    val examplesJson: String = "[]",
    @ColumnInfo(name = "synonyms_json")
    val synonymsJson: String = "[]",
    @ColumnInfo(name = "search_text")
    val searchText: String
) {
    fun toDomain(): DictionaryEntry = DictionaryEntry(
        id = id,
        packId = packId,
        word = word,
        normalizedWord = normalizedWord,
        phonetic = phonetic,
        partOfSpeech = partOfSpeech,
        definitions = DictionaryCodec.decodeDefinitions(definitionsJson),
        examples = DictionaryCodec.decodeExamples(examplesJson),
        synonyms = DictionaryCodec.decodeSynonyms(synonymsJson)
    )
}
