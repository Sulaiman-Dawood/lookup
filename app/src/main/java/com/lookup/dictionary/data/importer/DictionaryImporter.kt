package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence

data class RawImportedEntry(
    val word: String,
    val phonetic: String? = null,
    val partOfSpeech: String = "general",
    val definitions: List<DefinitionGroup>,
    val examples: List<ExampleSentence> = emptyList(),
    val synonyms: List<String> = emptyList()
)

data class ImportedPackPayload(
    val packName: String,
    val description: String,
    val sourceFormat: String,
    val entries: List<RawImportedEntry>
)

sealed interface ImportResult {
    data class Success(
        val packId: String,
        val packName: String,
        val entryCount: Int,
        val format: String
    ) : ImportResult

    data class Error(val message: String) : ImportResult
}

/**
 * Clean abstraction for offline dictionary format importers
 * (JSON, CSV/TSV, SQLite .db, and StarDict .ifo/.idx/.dict).
 */
interface DictionaryImporter {
    val formatName: String
    val supportedExtensions: Set<String>

    fun canHandle(fileNames: List<String>): Boolean {
        return fileNames.any { name ->
            val lower = name.lowercase()
            supportedExtensions.any { ext -> lower.endsWith(ext) }
        }
    }

    suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload
}
