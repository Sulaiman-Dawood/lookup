package com.lookup.dictionary.data.importer

import android.content.Context
import android.net.Uri
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.util.TextSanitizer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * StarDict (.ifo / .idx / .dict / .dict.dz) offline dictionary importer.
 *
 * Accepts either:
 * - A `.zip` archive containing the `.ifo`, `.idx`, and `.dict` (or `.dict.dz`) files, OR
 * - Multi-selected `.ifo`, `.idx`, and `.dict` (or `.dict.dz`) files from Android SAF.
 */
class StarDictImporter : DictionaryImporter {

    override val formatName: String = "StarDict"
    override val supportedExtensions: Set<String> = setOf(".ifo", ".idx", ".dict", ".dict.dz", ".zip")

    override suspend fun parse(
        context: Context,
        uris: List<Uri>,
        displayNames: List<String>
    ): ImportedPackPayload {
        var ifoBytes: ByteArray? = null
        var idxBytes: ByteArray? = null
        var dictBytes: ByteArray? = null
        var isDictGzipped = false
        var fallbackName = "StarDict Dictionary"

        val zipIndex = displayNames.indexOfFirst { it.lowercase().endsWith(".zip") }
        if (zipIndex >= 0) {
            fallbackName = displayNames[zipIndex].substringBeforeLast('.').ifBlank { fallbackName }
            context.contentResolver.openInputStream(uris[zipIndex])?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val lower = entry.name.lowercase()
                        when {
                            lower.endsWith(".ifo") -> ifoBytes = zis.readBytes()
                            lower.endsWith(".idx") -> idxBytes = zis.readBytes()
                            lower.endsWith(".dict.dz") -> {
                                dictBytes = zis.readBytes()
                                isDictGzipped = true
                            }
                            lower.endsWith(".dict") -> {
                                dictBytes = zis.readBytes()
                                isDictGzipped = false
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Unable to open StarDict .zip archive")
        } else {
            uris.zip(displayNames).forEach { (uri, name) ->
                val lower = name.lowercase()
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read $name")
                when {
                    lower.endsWith(".ifo") -> {
                        ifoBytes = bytes
                        fallbackName = name.substringBeforeLast('.').ifBlank { fallbackName }
                    }
                    lower.endsWith(".idx") -> idxBytes = bytes
                    lower.endsWith(".dict.dz") -> {
                        dictBytes = bytes
                        isDictGzipped = true
                    }
                    lower.endsWith(".dict") -> {
                        dictBytes = bytes
                        isDictGzipped = false
                    }
                }
            }
        }

        val resolvedIfo = ifoBytes ?: error("StarDict import requires a .ifo file")
        val resolvedIdx = idxBytes ?: error("StarDict import requires a .idx file")
        val resolvedDictRaw = dictBytes ?: error("StarDict import requires a .dict or .dict.dz file")
        val resolvedDict = if (isDictGzipped) {
            GZIPInputStream(ByteArrayInputStream(resolvedDictRaw)).use { it.readBytes() }
        } else {
            resolvedDictRaw
        }

        return parseStarDictBytes(resolvedIfo, resolvedIdx, resolvedDict, fallbackName)
    }

    internal fun parseStarDictBytes(
        ifoBytes: ByteArray,
        idxBytes: ByteArray,
        dictBytes: ByteArray,
        fallbackName: String
    ): ImportedPackPayload {
        val metadata = parseIfo(ifoBytes.toString(Charsets.UTF_8))
        val bookName = metadata["bookname"]?.takeIf { it.isNotBlank() } ?: fallbackName
        val description = metadata["description"]?.takeIf { it.isNotBlank() }
            ?: "Imported StarDict offline dictionary"
        val offsetBits = metadata["idxoffsetbits"]?.toIntOrNull() ?: 32
        val is64Bit = offsetBits == 64

        val entries = mutableListOf<RawImportedEntry>()
        val stream = DataInputStream(ByteArrayInputStream(idxBytes))
        val wordBuf = ByteArrayOutputStream(64)

        while (true) {
            wordBuf.reset()
            val first = stream.read()
            if (first == -1) break
            var b = first
            while (b != 0 && b != -1) {
                wordBuf.write(b)
                b = stream.read()
            }
            if (b == -1) break

            val word = wordBuf.toString("UTF-8").trim()
            val offset: Long
            val size: Int
            try {
                offset = if (is64Bit) stream.readLong() else stream.readInt().toLong() and 0xFFFFFFFFL
                size = stream.readInt()
            } catch (_: EOFException) {
                break
            }

            if (word.isEmpty() || offset < 0 || size <= 0 || offset + size > dictBytes.size) continue

            val rawDef = String(dictBytes, offset.toInt(), size, Charsets.UTF_8)
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (rawDef.isEmpty()) continue

            val definitionGroup = if (TextSanitizer.containsArabic(rawDef)) {
                DefinitionGroup(english = "", arabic = rawDef)
            } else {
                DefinitionGroup(english = rawDef, arabic = "")
            }

            entries.add(
                RawImportedEntry(
                    word = word,
                    partOfSpeech = "general",
                    definitions = listOf(definitionGroup)
                )
            )
        }

        require(entries.isNotEmpty()) { "No entries could be decoded from StarDict package" }
        return ImportedPackPayload(
            packName = bookName,
            description = description,
            sourceFormat = formatName,
            entries = entries
        )
    }

    internal fun parseIfo(ifoText: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        ifoText.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                map[key] = value
            }
        }
        return map
    }
}
