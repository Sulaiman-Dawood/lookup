package com.lookup.dictionary.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class DefinitionGroup(
    val context: String? = null,
    val english: String,
    val arabic: String
)

@Immutable
data class ExampleSentence(
    val english: String,
    val arabic: String? = null
)

@Immutable
data class DictionaryEntry(
    val id: Long = 0L,
    val packId: String,
    val word: String,
    val normalizedWord: String,
    val phonetic: String? = null,
    val partOfSpeech: String,
    val definitions: List<DefinitionGroup>,
    val examples: List<ExampleSentence> = emptyList(),
    val synonyms: List<String> = emptyList()
)

@Immutable
data class LookupResult(
    val query: String,
    val sanitizedQuery: String,
    val matchedTerm: String?,
    val entries: List<DictionaryEntry>,
    val suggestions: List<DictionaryEntry> = emptyList(),
    val lookupTimeMs: Long = 0L,
    val isFromOnline: Boolean = false,
    val formOfNote: String? = null,
    val resolvedFromWord: String? = null
)
