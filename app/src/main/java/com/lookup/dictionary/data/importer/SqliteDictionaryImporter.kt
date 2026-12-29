package com.lookup.dictionary.data.importer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence
import java.io.File

/**
 * Imports external offline SQLite `.db` / `.sqlite` dictionary files.
 * Auto-discovers common dictionary table and column layouts.
 */
class SqliteDictionaryImporter : DictionaryImporter {

    override val formatName: String = "SQLite"
    override val supportedExtensions: Set<String> = setOf(".db", ".sqlite", ".sqlite3")

    override suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload {
        val uri = uris.firstOrNull() ?: error("No SQLite database selected")
        val fileName = displayNames.firstOrNull().orEmpty()
        val packName = fileName.substringBeforeLast('.').ifBlank { "SQLite Dictionary" }

        val tempFile = File.createTempFile("import_dict_", ".db", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Unable to read selected SQLite file")

            return readSqliteFile(tempFile, packName)
        } finally {
            tempFile.delete()
        }
    }

    private fun readSqliteFile(dbFile: File, packName: String): ImportedPackPayload {
        val db = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        )
        db.use { sqlite ->
            val candidateTables = mutableListOf<String>()
            sqlite.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' AND name NOT LIKE '%_fts%'",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    candidateTables.add(c.getString(0))
                }
            }

            var selectedTable: String? = null
            var columns = emptyList<String>()
            for (table in candidateTables) {
                val cols = readColumns(sqlite, table)
                val lowerCols = cols.map { it.lowercase() }
                val hasWord = lowerCols.any { it in WORD_COLUMNS }
                val hasMeaning = lowerCols.any { it in EN_COLUMNS || it in AR_COLUMNS }
                if (hasWord && hasMeaning) {
                    selectedTable = table
                    columns = cols
                    break
                }
            }

            val table = selectedTable ?: error(
                "Could not locate a dictionary table with word & definition columns in ${dbFile.name}"
            )
            val colMap = columns.associateBy { it.lowercase() }
            val wordCol = WORD_COLUMNS.firstNotNullOf { colMap[it] }
            val phoneticCol = PHONETIC_COLUMNS.firstNotNullOfOrNull { colMap[it] }
            val posCol = POS_COLUMNS.firstNotNullOfOrNull { colMap[it] }
            val enCol = EN_COLUMNS.firstNotNullOfOrNull { colMap[it] }
            val arCol = AR_COLUMNS.firstNotNullOfOrNull { colMap[it] }
            val exampleCol = EXAMPLE_COLUMNS.firstNotNullOfOrNull { colMap[it] }
            val synonymCol = SYNONYM_COLUMNS.firstNotNullOfOrNull { colMap[it] }

            val entries = mutableListOf<RawImportedEntry>()
            sqlite.rawQuery("SELECT * FROM \"$table\"", null).use { cursor ->
                val idxWord = cursor.getColumnIndex(wordCol)
                val idxPhonetic = phoneticCol?.let { cursor.getColumnIndex(it) } ?: -1
                val idxPos = posCol?.let { cursor.getColumnIndex(it) } ?: -1
                val idxEn = enCol?.let { cursor.getColumnIndex(it) } ?: -1
                val idxAr = arCol?.let { cursor.getColumnIndex(it) } ?: -1
                val idxEx = exampleCol?.let { cursor.getColumnIndex(it) } ?: -1
                val idxSyn = synonymCol?.let { cursor.getColumnIndex(it) } ?: -1

                while (cursor.moveToNext()) {
                    val word = cursor.getString(idxWord)?.trim().orEmpty()
                    if (word.isEmpty()) continue
                    val en = if (idxEn >= 0) cursor.getString(idxEn)?.trim().orEmpty() else ""
                    val ar = if (idxAr >= 0) cursor.getString(idxAr)?.trim().orEmpty() else ""
                    if (en.isEmpty() && ar.isEmpty()) continue

                    val phonetic = if (idxPhonetic >= 0) cursor.getString(idxPhonetic)?.trim()?.takeIf { it.isNotEmpty() } else null
                    val pos = if (idxPos >= 0) cursor.getString(idxPos)?.trim().orEmpty().ifEmpty { "general" } else "general"
                    val examples = if (idxEx >= 0) {
                        cursor.getString(idxEx)?.split('|', '\n')?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }?.map { ExampleSentence(english = it) }.orEmpty()
                    } else emptyList()
                    val synonyms = if (idxSyn >= 0) {
                        cursor.getString(idxSyn)?.split('|', ',', ';')?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }.orEmpty()
                    } else emptyList()

                    entries.add(
                        RawImportedEntry(
                            word = word,
                            phonetic = phonetic,
                            partOfSpeech = pos,
                            definitions = listOf(DefinitionGroup(english = en, arabic = ar)),
                            examples = examples,
                            synonyms = synonyms
                        )
                    )
                }
            }

            require(entries.isNotEmpty()) { "Selected SQLite database contained no readable entries" }
            return ImportedPackPayload(
                packName = packName,
                description = "Imported offline SQLite dictionary ($table)",
                sourceFormat = formatName,
                entries = entries
            )
        }
    }

    private fun readColumns(db: SQLiteDatabase, table: String): List<String> {
        val cols = mutableListOf<String>()
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0) cols.add(c.getString(nameIdx))
            }
        }
        return cols
    }

    companion object {
        private val WORD_COLUMNS = listOf("word", "headword", "term", "entry", "lemma")
        private val PHONETIC_COLUMNS = listOf("phonetic", "ipa", "pronunciation")
        private val POS_COLUMNS = listOf("part_of_speech", "pos", "word_type", "category")
        private val EN_COLUMNS = listOf("english", "definition", "definitions", "meaning", "en", "gloss")
        private val AR_COLUMNS = listOf("arabic", "ar", "translation", "ar_meaning", "arabic_meaning")
        private val EXAMPLE_COLUMNS = listOf("examples", "example", "sentence")
        private val SYNONYM_COLUMNS = listOf("synonyms", "synonym", "related")
    }
}
