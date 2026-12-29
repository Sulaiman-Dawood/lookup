package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

class DictionaryImporterRegistry(
    private val importers: List<DictionaryImporter> = listOf(
        ReaderDictImporter(),
        WiktionaryJsonlImporter(),
        JsonDictionaryImporter(),
        CsvDictionaryImporter(),
        SqliteDictionaryImporter(),
        StarDictImporter()
    )
) {

    suspend fun parseUris(context: Context, uris: List<Uri>): ImportedPackPayload {
        require(uris.isNotEmpty()) { "Select at least one dictionary file" }
        val names = uris.map { resolveDisplayName(context, it) }
        val importer = importers.firstOrNull { it.canHandle(names) }
            ?: error(
                "Unsupported format (${names.joinToString()}). Supported: reader.dict (.zip), Wiktionary (.jsonl/.jsonl.gz), JSON, CSV, SQLite (.db), StarDict."
            )
        return importer.parse(context, uris, names)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "dictionary"
    }
}
