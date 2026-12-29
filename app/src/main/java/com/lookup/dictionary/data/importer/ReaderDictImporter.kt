package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.util.TextSanitizer
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Streaming parser for reader.dict (`dicthtml-*-*.zip`) Wiktionary archives.
 *
 * Each `.html` file inside the archive is individually gzip-compressed and contains
 * one `<w>...</w>` entry per line with definitions (`<ol><li>`), etymology (`<p>` after `</ol>`),
 * and inflected/dialectal variants (`<var><variant name="..."/></var>`).
 */
class ReaderDictImporter : DictionaryImporter {

    override val formatName: String = "reader.dict"
    override val supportedExtensions: Set<String> = setOf(".zip")

    override fun canHandle(fileNames: List<String>): Boolean {
        return fileNames.any { it.lowercase().contains("dicthtml") && it.lowercase().endsWith(".zip") }
    }

    override suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload {
        val uri = uris.firstOrNull() ?: error("No reader.dict archive selected")
        val fileName = displayNames.firstOrNull().orEmpty()
        val packName = fileName.substringBeforeLast('.').ifBlank { "reader.dict Dictionary" }
        val collected = ArrayList<RawImportedEntry>(1024)

        context.contentResolver.openInputStream(uri)?.use { stream ->
            streamParseZip(stream, batchSize = 1500) { batch ->
                collected.addAll(batch)
            }
        } ?: error("Unable to open selected reader.dict archive")

        require(collected.isNotEmpty()) { "No entries found in reader.dict archive" }
        return ImportedPackPayload(
            packName = packName,
            description = "Offline reader.dict Wiktionary (with etymology)",
            sourceFormat = formatName,
            entries = collected
        )
    }

    suspend fun streamParseZip(
        zipStream: InputStream,
        batchSize: Int = 2000,
        onProgressEntries: ((Int) -> Unit)? = null,
        onBatch: suspend (List<RawImportedEntry>) -> Unit
    ): Int {
        val batch = ArrayList<RawImportedEntry>(batchSize)
        var totalParsed = 0

        ZipInputStream(BufferedInputStream(zipStream, 64 * 1024)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.lowercase()
                if (!entry.isDirectory && name.endsWith(".html")) {
                    val rawBytes = zis.readBytes()
                    if (rawBytes.size >= 2) {
                        val isGzip = (rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte())
                        val htmlStream: InputStream = if (isGzip) {
                            GZIPInputStream(ByteArrayInputStream(rawBytes))
                        } else {
                            ByteArrayInputStream(rawBytes)
                        }
                        BufferedReader(InputStreamReader(htmlStream, Charsets.UTF_8)).use { reader ->
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (!line.contains("<w>")) continue
                                val parsed = parseWordLine(line) ?: continue
                                batch.add(parsed)
                                totalParsed++
                                if (batch.size >= batchSize) {
                                    onBatch(batch.toList())
                                    batch.clear()
                                    onProgressEntries?.invoke(totalParsed)
                                }
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
            onProgressEntries?.invoke(totalParsed)
        }

        return totalParsed
    }

    internal fun parseWordLine(line: String): RawImportedEntry? {
        val wordMatch = WORD_NAME_REGEX.find(line) ?: return null
        val word = decodeEntities(wordMatch.groupValues[1]).trim()
        if (word.isEmpty()) return null

        // Extract optional IPA pronunciation (e.g. /ˈwɜːd/ or [wɜːd]) before <ol>
        val olStart = line.indexOf("<ol>")
        val headerPart = if (olStart > 0) line.substring(0, olStart) else line
        val phonetic = IPA_REGEX.find(stripHtml(headerPart))?.value?.trim()

        // Extract part of speech: last <b>...</b> in header after the headword
        val boldMatches = BOLD_REGEX.findAll(headerPart).map { stripHtml(it.groupValues[1]) }.toList()
        val pos = if (boldMatches.size >= 2) {
            boldMatches.last().ifBlank { "general" }
        } else {
            "general"
        }

        // Extract definitions from <li>...</li> inside <ol>...</ol>
        val definitions = mutableListOf<DefinitionGroup>()
        val olEnd = line.lastIndexOf("</ol>")
        if (olStart >= 0 && olEnd > olStart) {
            val olContent = line.substring(olStart, olEnd)
            for (li in LI_REGEX.findAll(olContent)) {
                if (definitions.size >= 6) break
                val defText = stripHtml(li.groupValues[1])
                if (defText.isNotEmpty()) {
                    if (TextSanitizer.containsArabic(defText)) {
                        definitions.add(DefinitionGroup(english = "", arabic = defText))
                    } else {
                        definitions.add(DefinitionGroup(english = defText, arabic = ""))
                    }
                }
            }
        }

        if (definitions.isEmpty()) return null

        // Extract etymology from <p>...</p> appearing after </ol>
        if (olEnd > 0) {
            val afterOl = line.substring(olEnd + 5)
            val varIdx = afterOl.indexOf("<var>")
            val etymRegion = if (varIdx >= 0) afterOl.substring(0, varIdx) else afterOl
            val etymMatch = ETYM_P_REGEX.find(etymRegion)
            val etymText = etymMatch?.let { stripHtml(it.groupValues[1]) }.orEmpty()
            if (etymText.isNotBlank()) {
                definitions.add(
                    DefinitionGroup(
                        context = "Etymology",
                        english = etymText,
                        arabic = ""
                    )
                )
            }
        }

        // Extract inflected forms & dialectal variants from <var><variant name="..."/></var>
        val variants = LinkedHashSet<String>()
        val varStart = line.indexOf("<var>")
        if (varStart >= 0) {
            val varPart = line.substring(varStart)
            for (vm in VARIANT_REGEX.findAll(varPart)) {
                if (variants.size >= 12) break
                val v = decodeEntities(vm.groupValues[1]).trim()
                if (v.isNotEmpty() && !v.equals(word, ignoreCase = true)) {
                    variants.add(v)
                }
            }
        }

        return RawImportedEntry(
            word = word,
            phonetic = phonetic,
            partOfSpeech = pos,
            definitions = definitions,
            examples = emptyList(),
            synonyms = variants.toList()
        )
    }

    private fun stripHtml(html: String): String {
        if (html.isBlank()) return ""
        val spaced = html
            .replace(BLOCK_TAG_REGEX, " ")
            .replace(TAG_REGEX, "")
        return decodeEntities(spaced)
            .replace(WS_REGEX, " ")
            .trim()
    }

    private fun decodeEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    companion object {
        private val WORD_NAME_REGEX = Regex("<a\\s+name=\"([^\"]+)\"")
        private val BOLD_REGEX = Regex("<b>(.*?)</b>")
        private val LI_REGEX = Regex("<li>(.*?)</li>")
        private val ETYM_P_REGEX = Regex("<p>(.*?)</p>")
        private val VARIANT_REGEX = Regex("<variant\\s+name=\"([^\"]+)\"")
        private val IPA_REGEX = Regex("/[^/\\s][^/]{1,40}/")
        private val BLOCK_TAG_REGEX = Regex("</?(?:br|p|div|li|ol|ul)[^>]*>", RegexOption.IGNORE_CASE)
        private val TAG_REGEX = Regex("<[^>]+>")
        private val WS_REGEX = Regex("\\s+")
    }
}
