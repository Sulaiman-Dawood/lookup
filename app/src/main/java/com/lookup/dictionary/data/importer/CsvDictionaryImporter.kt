package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * RFC-4180 aware CSV/TSV dictionary importer.
 *
 * Expected header (flexible column names, case-insensitive) or positional columns:
 * word, phonetic, part_of_speech, english, arabic, examples, synonyms
 * Multiple definitions/examples/synonyms in a single cell can be separated by `|`.
 */
class CsvDictionaryImporter : DictionaryImporter {

    override val formatName: String = "CSV"
    override val supportedExtensions: Set<String> = setOf(".csv", ".tsv", ".txt")

    override suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload {
        val uri = uris.firstOrNull() ?: error("No CSV/TSV file selected")
        val fileName = displayNames.firstOrNull().orEmpty()
        val isTsv = fileName.lowercase().endsWith(".tsv")
        val packName = fileName.substringBeforeLast('.').ifBlank { "CSV Dictionary" }

        context.contentResolver.openInputStream(uri)?.use { stream ->
            return parseStream(stream, packName, forceTab = isTsv)
        } ?: error("Unable to open selected CSV file")
    }

    fun parseStream(
        inputStream: InputStream,
        packName: String,
        forceTab: Boolean = false
    ): ImportedPackPayload {
        val lines = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
            reader.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        }
        require(lines.isNotEmpty()) { "CSV file is empty" }

        val delimiter = if (forceTab || lines.first().count { it == '\t' } > lines.first().count { it == ',' }) {
            '\t'
        } else {
            ','
        }

        val firstRow = splitCsvLine(lines.first(), delimiter).map { it.trim().lowercase() }
        val hasHeader = firstRow.any { it in setOf("word", "term", "headword", "english", "arabic", "definition") }

        val colWord = if (hasHeader) firstRow.indexOfFirst { it in setOf("word", "term", "headword") }.takeIf { it >= 0 } ?: 0 else 0
        val colPhonetic = if (hasHeader) firstRow.indexOfFirst { it in setOf("phonetic", "ipa", "pronunciation") } else 1
        val colPos = if (hasHeader) firstRow.indexOfFirst { it in setOf("part_of_speech", "pos", "type") } else 2
        val colEn = if (hasHeader) firstRow.indexOfFirst { it in setOf("english", "en", "definition", "definitions", "meaning") } else 3
        val colAr = if (hasHeader) firstRow.indexOfFirst { it in setOf("arabic", "ar", "translation", "ar_meaning") } else 4
        val colExamples = if (hasHeader) firstRow.indexOfFirst { it in setOf("examples", "example") } else 5
        val colSynonyms = if (hasHeader) firstRow.indexOfFirst { it in setOf("synonyms", "synonym", "related") } else 6

        val startIndex = if (hasHeader) 1 else 0
        val entries = ArrayList<RawImportedEntry>(lines.size)

        for (i in startIndex until lines.size) {
            val row = splitCsvLine(lines[i], delimiter)
            val word = row.getOrNull(colWord)?.trim().orEmpty()
            if (word.isEmpty()) continue

            val phonetic = row.getOrNull(colPhonetic)?.trim()?.takeIf { it.isNotEmpty() }
            val pos = row.getOrNull(colPos)?.trim().orEmpty().ifEmpty { "general" }
            val enRaw = row.getOrNull(colEn)?.trim().orEmpty()
            val arRaw = row.getOrNull(colAr)?.trim().orEmpty()

            // Allow simple 2-column CSV: word, meaning
            val effectiveEn = if (!hasHeader && row.size == 2) row[1].trim() else enRaw
            val effectiveAr = if (!hasHeader && row.size == 2) "" else arRaw

            val enParts = effectiveEn.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            val arParts = effectiveAr.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            val maxDefs = maxOf(enParts.size, arParts.size)
            if (maxDefs == 0) continue

            val definitions = (0 until maxDefs).map { idx ->
                DefinitionGroup(
                    english = enParts.getOrElse(idx) { "" },
                    arabic = arParts.getOrElse(idx) { "" }
                )
            }

            val examples = row.getOrNull(colExamples)
                ?.split('|')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.map { ExampleSentence(english = it) }
                .orEmpty()

            val synonyms = row.getOrNull(colSynonyms)
                ?.split('|', ';', ',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            entries.add(
                RawImportedEntry(
                    word = word,
                    phonetic = phonetic,
                    partOfSpeech = pos,
                    definitions = definitions,
                    examples = examples,
                    synonyms = synonyms
                )
            )
        }

        require(entries.isNotEmpty()) { "No valid entries found in CSV/TSV file" }
        return ImportedPackPayload(
            packName = packName,
            description = "Imported offline ${if (delimiter == '\t') "TSV" else "CSV"} dictionary",
            sourceFormat = if (delimiter == '\t') "TSV" else "CSV",
            entries = entries
        )
    }

    internal fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
