package com.lookup.dictionary.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import androidx.room.withTransaction
import com.lookup.dictionary.data.importer.DictionaryImporterRegistry
import com.lookup.dictionary.data.importer.ImportResult
import com.lookup.dictionary.data.importer.RawImportedEntry
import com.lookup.dictionary.data.importer.ReaderDictImporter
import com.lookup.dictionary.data.local.DictionaryCodec
import com.lookup.dictionary.data.local.FtsIndexHelper
import com.lookup.dictionary.data.local.LookUpDatabase
import com.lookup.dictionary.data.local.entity.BookmarkEntity
import com.lookup.dictionary.data.local.entity.DictionaryEntryEntity
import com.lookup.dictionary.data.local.entity.DictionaryPackEntity
import com.lookup.dictionary.data.local.entity.HistoryEntity
import com.lookup.dictionary.data.remote.ReaderDictPack
import com.lookup.dictionary.data.remote.WiktionaryOnlineService
import com.lookup.dictionary.domain.model.BookmarkItem
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.DictionaryPack
import com.lookup.dictionary.domain.model.HistoryItem
import com.lookup.dictionary.domain.model.LookupResult
import com.lookup.dictionary.domain.util.InflectionResolver
import com.lookup.dictionary.domain.util.TextSanitizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.coroutineContext

sealed interface DownloadStage {
    data class DownloadingAndIndexing(val indexedEntries: Int) : DownloadStage
    data object OptimizingIndex : DownloadStage
}

class DictionaryRepository(
    private val context: Context,
    private val database: LookUpDatabase,
    private val importerRegistry: DictionaryImporterRegistry = DictionaryImporterRegistry(),
    private val readerDictImporter: ReaderDictImporter = ReaderDictImporter(),
    private val wiktionaryOnlineService: WiktionaryOnlineService = WiktionaryOnlineService()
) {
    private val dictionaryDao = database.dictionaryDao()
    private val packDao = database.dictionaryPackDao()
    private val historyDao = database.historyDao()
    private val bookmarkDao = database.bookmarkDao()

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val memoryCache = LruCache<String, LookupResult>(120)

    @Volatile
    private var legacyCleaned = false

    suspend fun ensureReady() {
        if (legacyCleaned) return
        withContext(Dispatchers.IO) {
            if (legacyCleaned) return@withContext
            // Clean up any legacy pre-installed starter pack from earlier dev builds
            val legacyStarter = packDao.getPack("starter_en_ar_v1")
            if (legacyStarter != null) {
                val writableDb = database.openHelper.writableDatabase
                FtsIndexHelper.pauseTriggersForBulkImport(writableDb)
                try {
                    database.withTransaction {
                        packDao.deletePackById("starter_en_ar_v1")
                    }
                } finally {
                    FtsIndexHelper.resumeTriggersAndRebuild(writableDb)
                }
            }
            legacyCleaned = true
        }
    }

    /**
     * Fast Local-First → Online-Fallback lookup with automatic inflection/lemma resolution:
     * 1. In-memory LRU cache (<1ms)
     * 2. Local Room DB (installed offline dictionaries + Wiktionary cache, <5ms)
     * 3. Online Wiktionary REST API when not cached locally, cached asynchronously
     * 4. Automatically resolves "past participle of X" / "plural of X" stubs to X's full definition
     */
    suspend fun lookupWord(
        rawQuery: String,
        recordHistory: Boolean = true
    ): LookupResult = withContext(Dispatchers.IO) {
        ensureReady()
        val start = SystemClock.elapsedRealtime()
        val sanitized = TextSanitizer.sanitizeSelection(rawQuery)
        val normalized = TextSanitizer.normalizeForIndex(sanitized)

        if (normalized.isEmpty()) {
            return@withContext LookupResult(
                query = rawQuery,
                sanitizedQuery = "",
                matchedTerm = null,
                entries = emptyList(),
                suggestions = emptyList(),
                lookupTimeMs = SystemClock.elapsedRealtime() - start
            )
        }

        // 0. Instant in-memory LRU cache hit
        memoryCache.get(normalized)?.let { cached ->
            if (recordHistory && cached.entries.isNotEmpty()) {
                backgroundScope.launch { recordHistoryEntry(cached.entries.first()) }
            }
            return@withContext cached.copy(
                query = rawQuery,
                sanitizedQuery = sanitized,
                lookupTimeMs = SystemClock.elapsedRealtime() - start
            )
        }

        // 1. Fast local exact match (offline packs + previously cached Wiktionary entries)
        val localExact = dictionaryDao.findExact(normalized).map { it.toDomain() }
        if (localExact.isNotEmpty()) {
            val resolved = resolveInflectionIfNeeded(
                entries = localExact,
                queriedWord = sanitized,
                queriedNormalized = normalized,
                isFromOnline = localExact.all { it.packId == WiktionaryOnlineService.WIKTIONARY_CACHE_PACK_ID }
            )
            val result = LookupResult(
                query = rawQuery,
                sanitizedQuery = sanitized,
                matchedTerm = resolved.entries.firstOrNull()?.word,
                entries = resolved.entries,
                suggestions = emptyList(),
                lookupTimeMs = SystemClock.elapsedRealtime() - start,
                isFromOnline = resolved.isFromOnline,
                formOfNote = resolved.formOfNote,
                resolvedFromWord = resolved.resolvedFromWord
            )
            memoryCache.put(normalized, result)
            if (recordHistory && result.entries.isNotEmpty()) {
                backgroundScope.launch { recordHistoryEntry(result.entries.first()) }
            }
            return@withContext result
        }

        // 2. Online Wiktionary when not yet in local DB
        val onlineAvailable = hasInternetConnection()
        if (onlineAvailable) {
            var onlineEntries = wiktionaryOnlineService.lookup(sanitized)
            var matchedRootNote: String? = null
            var resolvedFrom: String? = null

            if (onlineEntries.isEmpty()) {
                for (root in TextSanitizer.candidateRoots(normalized).take(3)) {
                    onlineEntries = wiktionaryOnlineService.lookup(root)
                    if (onlineEntries.isNotEmpty()) {
                        matchedRootNote = "base form: $root"
                        resolvedFrom = sanitized
                        break
                    }
                }
            }

            if (onlineEntries.isNotEmpty()) {
                val resolved = resolveInflectionIfNeeded(
                    entries = onlineEntries,
                    queriedWord = sanitized,
                    queriedNormalized = normalized,
                    isFromOnline = true
                )
                val finalNote = resolved.formOfNote ?: matchedRootNote
                val finalResolvedFrom = resolved.resolvedFromWord ?: resolvedFrom

                // Cache asynchronously so we never block the UI response on SQLite writes
                backgroundScope.launch { cacheWiktionaryEntries(resolved.entries) }

                val result = LookupResult(
                    query = rawQuery,
                    sanitizedQuery = sanitized,
                    matchedTerm = resolved.entries.firstOrNull()?.word,
                    entries = resolved.entries,
                    suggestions = emptyList(),
                    lookupTimeMs = SystemClock.elapsedRealtime() - start,
                    isFromOnline = true,
                    formOfNote = finalNote,
                    resolvedFromWord = finalResolvedFrom
                )
                memoryCache.put(normalized, result)
                if (recordHistory) {
                    backgroundScope.launch { recordHistoryEntry(resolved.entries.first()) }
                }
                return@withContext result
            }
        }

        // 3. Offline lemma roots + FTS5 suggestions fallback
        var localEntities = emptyList<DictionaryEntryEntity>()
        var matchedTerm: String? = null
        var formNote: String? = null
        var resolvedFrom: String? = null

        val roots = TextSanitizer.candidateRoots(normalized)
        if (roots.isNotEmpty()) {
            val rootMatches = dictionaryDao.findByNormalizedWords(roots)
            if (rootMatches.isNotEmpty()) {
                val bestKey = roots.firstOrNull { root ->
                    rootMatches.any { it.normalizedWord == root }
                } ?: rootMatches.first().normalizedWord
                localEntities = rootMatches.filter { it.normalizedWord == bestKey }
                matchedTerm = localEntities.firstOrNull()?.word
                formNote = "base form: ${matchedTerm ?: bestKey}"
                resolvedFrom = sanitized
            }
        }

        val localEntries = localEntities.map { it.toDomain() }
        val resolvedOffline = if (localEntries.isNotEmpty()) {
            resolveInflectionIfNeeded(
                entries = localEntries,
                queriedWord = sanitized,
                queriedNormalized = normalized,
                isFromOnline = false
            )
        } else {
            ResolvedEntries(emptyList(), false, null, null)
        }

        val suggestions = if (resolvedOffline.entries.isEmpty()) searchInternal(sanitized, 8) else emptyList()

        val result = LookupResult(
            query = rawQuery,
            sanitizedQuery = sanitized,
            matchedTerm = resolvedOffline.entries.firstOrNull()?.word ?: matchedTerm,
            entries = resolvedOffline.entries,
            suggestions = suggestions,
            lookupTimeMs = SystemClock.elapsedRealtime() - start,
            isFromOnline = resolvedOffline.isFromOnline,
            formOfNote = resolvedOffline.formOfNote ?: formNote,
            resolvedFromWord = resolvedOffline.resolvedFromWord ?: resolvedFrom
        )
        if (result.entries.isNotEmpty()) {
            memoryCache.put(normalized, result)
            if (recordHistory) {
                backgroundScope.launch { recordHistoryEntry(result.entries.first()) }
            }
        }
        result
    }

    private data class ResolvedEntries(
        val entries: List<DictionaryEntry>,
        val isFromOnline: Boolean,
        val formOfNote: String?,
        val resolvedFromWord: String?
    )

    /**
     * If the looked-up entries only say "past participle of write" or "plural of box",
     * automatically fetches the base word's real definitions (local DB first, then online)
     * and merges them while preserving a clean inflection note.
     */
    private suspend fun resolveInflectionIfNeeded(
        entries: List<DictionaryEntry>,
        queriedWord: String,
        queriedNormalized: String,
        isFromOnline: Boolean
    ): ResolvedEntries {
        val formMatch = InflectionResolver.findPrimaryBaseWord(entries, queriedNormalized)
            ?: return ResolvedEntries(entries, isFromOnline, null, null)

        val baseNormalized = TextSanitizer.normalizeForIndex(formMatch.baseWord)
        if (baseNormalized.isEmpty() || baseNormalized == queriedNormalized) {
            return ResolvedEntries(entries, isFromOnline, null, null)
        }

        // Try local DB for base word first
        var baseEntries = dictionaryDao.findExact(baseNormalized).map { it.toDomain() }
        var resolvedOnline = isFromOnline

        // If not in local DB, try online Wiktionary
        if (baseEntries.isEmpty() && hasInternetConnection()) {
            baseEntries = wiktionaryOnlineService.lookup(formMatch.baseWord)
            if (baseEntries.isNotEmpty()) {
                resolvedOnline = true
                backgroundScope.launch { cacheWiktionaryEntries(baseEntries) }
            }
        }

        if (baseEntries.isEmpty()) {
            return ResolvedEntries(entries, isFromOnline, null, null)
        }

        val merged = InflectionResolver.mergeWithBaseEntries(entries, baseEntries)
        return ResolvedEntries(
            entries = merged,
            isFromOnline = resolvedOnline,
            formOfNote = formMatch.note,
            resolvedFromWord = queriedWord
        )
    }

    private fun hasInternetConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private suspend fun cacheWiktionaryEntries(entries: List<DictionaryEntry>) {
        if (entries.isEmpty()) return
        runCatching {
            val packId = WiktionaryOnlineService.WIKTIONARY_CACHE_PACK_ID
            val wordsToReplace = entries.map { it.normalizedWord }.distinct()
            database.withTransaction {
                val existingPack = packDao.getPack(packId)
                packDao.upsert(
                    DictionaryPackEntity(
                        id = packId,
                        name = "Wiktionary Cache",
                        description = "Automatically saved from online Wiktionary lookups",
                        sourceFormat = "Wiktionary",
                        entryCount = (existingPack?.entryCount ?: 0) + entries.size,
                        isBuiltIn = true,
                        isEnabled = true,
                        installedAt = existingPack?.installedAt ?: System.currentTimeMillis()
                    )
                )
                dictionaryDao.deleteByPackAndWords(packId, wordsToReplace)
                val entities = entries.map { e ->
                    DictionaryEntryEntity(
                        packId = packId,
                        word = e.word,
                        normalizedWord = e.normalizedWord,
                        phonetic = e.phonetic,
                        partOfSpeech = e.partOfSpeech,
                        definitionsJson = DictionaryCodec.encodeDefinitions(e.definitions),
                        examplesJson = DictionaryCodec.encodeExamples(e.examples),
                        synonymsJson = DictionaryCodec.encodeSynonyms(e.synonyms),
                        searchText = TextSanitizer.normalizeArabic(
                            DictionaryCodec.buildSearchText(e.definitions, e.synonyms)
                        )
                    )
                }
                dictionaryDao.insertAll(entities)
            }
        }
    }

    suspend fun searchSuggestions(rawQuery: String, limit: Int = 20): List<DictionaryEntry> =
        withContext(Dispatchers.IO) {
            ensureReady()
            searchInternal(rawQuery, limit)
        }

    private suspend fun searchInternal(rawQuery: String, limit: Int): List<DictionaryEntry> {
        val cleaned = TextSanitizer.sanitizeSelection(rawQuery)
        if (cleaned.isEmpty()) return emptyList()

        val ftsQuery = FtsIndexHelper.buildRankedSearchQuery(cleaned, limit * 2)
        val rawResults = if (ftsQuery != null) {
            runCatching { dictionaryDao.searchFts(ftsQuery) }
                .getOrElse {
                    dictionaryDao.findPrefixMatches(TextSanitizer.normalizeForIndex(cleaned), limit * 2)
                }
        } else {
            dictionaryDao.findPrefixMatches(TextSanitizer.normalizeForIndex(cleaned), limit * 2)
        }

        val seen = LinkedHashSet<String>()
        val deduped = ArrayList<DictionaryEntry>(limit)
        for (entity in rawResults) {
            if (seen.add(entity.normalizedWord)) {
                deduped.add(entity.toDomain())
                if (deduped.size >= limit) break
            }
        }
        return deduped
    }

    fun observeHistory(limit: Int = 50): Flow<List<HistoryItem>> =
        historyDao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    suspend fun removeHistoryItem(normalizedWord: String) = withContext(Dispatchers.IO) {
        historyDao.deleteWord(normalizedWord)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        historyDao.clearAll()
    }

    fun observeBookmarks(): Flow<List<BookmarkItem>> =
        bookmarkDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeIsBookmarked(normalizedWord: String): Flow<Boolean> =
        bookmarkDao.observeIsBookmarked(normalizedWord)

    suspend fun toggleBookmark(entry: DictionaryEntry): Boolean = withContext(Dispatchers.IO) {
        val existing = bookmarkDao.isBookmarked(entry.normalizedWord)
        if (existing) {
            bookmarkDao.delete(entry.normalizedWord)
            false
        } else {
            val firstDef = entry.definitions.firstOrNull()
            bookmarkDao.insert(
                BookmarkEntity(
                    normalizedWord = entry.normalizedWord,
                    displayWord = entry.word,
                    phonetic = entry.phonetic,
                    partOfSpeech = entry.partOfSpeech,
                    previewArabic = firstDef?.arabic.orEmpty(),
                    previewEnglish = firstDef?.english.orEmpty(),
                    savedAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun removeBookmark(normalizedWord: String) = withContext(Dispatchers.IO) {
        bookmarkDao.delete(normalizedWord)
    }

    fun observePacks(): Flow<List<DictionaryPack>> =
        packDao.observePacks().map { list ->
            list.filterNot { it.id in CACHE_PACK_IDS }.map { it.toDomain() }
        }

    suspend fun clearOnlineCache() = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        val writableDb = database.openHelper.writableDatabase
        FtsIndexHelper.pauseTriggersForBulkImport(writableDb)
        try {
            database.withTransaction {
                CACHE_PACK_IDS.forEach { packId ->
                    packDao.deletePackById(packId)
                }
            }
        } finally {
            FtsIndexHelper.resumeTriggersAndRebuild(writableDb)
        }
    }

    suspend fun setPackEnabled(packId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        packDao.setEnabled(packId, enabled)
    }

    suspend fun deletePack(packId: String) = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        val writableDb = database.openHelper.writableDatabase
        FtsIndexHelper.pauseTriggersForBulkImport(writableDb)
        try {
            database.withTransaction {
                packDao.deleteUserPack(packId)
            }
        } finally {
            FtsIndexHelper.resumeTriggersAndRebuild(writableDb)
        }
    }

    /**
     * Streams a reader.dict `dicthtml-*-*.zip` Wiktionary archive (with etymology,
     * inflected forms, and variants) directly into Room + FTS5.
     */
    suspend fun downloadReaderDictPack(
        pack: ReaderDictPack,
        onStage: (DownloadStage) -> Unit
    ): ImportResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            onStage(DownloadStage.DownloadingAndIndexing(0))
            val conn = (URL(pack.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LookUpDictionaryApp/1.0")
            }
            connection = conn
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                error("Download failed (HTTP ${conn.responseCode})")
            }

            val writableDb = database.openHelper.writableDatabase
            FtsIndexHelper.pauseTriggersForBulkImport(writableDb)
            var totalInserted = 0
            try {
                database.withTransaction {
                    dictionaryDao.deleteByPack(pack.id)
                    packDao.upsert(
                        DictionaryPackEntity(
                            id = pack.id,
                            name = pack.languageName,
                            description = "",
                            sourceFormat = "reader.dict",
                            entryCount = 0,
                            isBuiltIn = false,
                            isEnabled = true,
                            installedAt = System.currentTimeMillis()
                        )
                    )

                    readerDictImporter.streamParseZip(
                        zipStream = conn.inputStream,
                        batchSize = 2000,
                        onProgressEntries = { count ->
                            onStage(DownloadStage.DownloadingAndIndexing(count))
                        }
                    ) { rawBatch ->
                        coroutineContext.ensureActive()
                        val entities = rawBatch.mapNotNull { it.toEntity(pack.id) }
                        if (entities.isNotEmpty()) {
                            dictionaryDao.insertAll(entities)
                            totalInserted += entities.size
                        }
                    }

                    require(totalInserted > 0) { "No entries decoded from archive" }

                    packDao.upsert(
                        DictionaryPackEntity(
                            id = pack.id,
                            name = pack.languageName,
                            description = "",
                            sourceFormat = "reader.dict",
                            entryCount = totalInserted,
                            isBuiltIn = false,
                            isEnabled = true,
                            installedAt = System.currentTimeMillis()
                        )
                    )
                }
                onStage(DownloadStage.OptimizingIndex)
            } finally {
                FtsIndexHelper.resumeTriggersAndRebuild(writableDb)
            }
            memoryCache.evictAll()

            ImportResult.Success(
                packId = pack.id,
                packName = pack.languageName,
                entryCount = totalInserted,
                format = "reader.dict"
            )
        } catch (t: Throwable) {
            ImportResult.Error(t.message ?: "Download failed. Check your connection and try again.")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun importDictionaryUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        runCatching {
            val payload = importerRegistry.parseUris(context, uris)
            val packId = "user_${UUID.randomUUID().toString().take(8)}"
            val entities = payload.entries.mapNotNull { it.toEntity(packId) }
            require(entities.isNotEmpty()) { "No indexable words found in selected file" }

            val writableDb = database.openHelper.writableDatabase
            FtsIndexHelper.pauseTriggersForBulkImport(writableDb)
            try {
                database.withTransaction {
                    packDao.upsert(
                        DictionaryPackEntity(
                            id = packId,
                            name = payload.packName,
                            description = payload.description,
                            sourceFormat = payload.sourceFormat,
                            entryCount = entities.size,
                            isBuiltIn = false,
                            isEnabled = true,
                            installedAt = System.currentTimeMillis()
                        )
                    )
                    entities.chunked(1000).forEach { batch ->
                        dictionaryDao.insertAll(batch)
                    }
                }
            } finally {
                FtsIndexHelper.resumeTriggersAndRebuild(writableDb)
            }
            memoryCache.evictAll()

            ImportResult.Success(
                packId = packId,
                packName = payload.packName,
                entryCount = entities.size,
                format = payload.sourceFormat
            )
        }.getOrElse { error ->
            ImportResult.Error(error.message ?: "Failed to import dictionary file")
        }
    }

    private fun RawImportedEntry.toEntity(packId: String): DictionaryEntryEntity? {
        val normalized = TextSanitizer.normalizeForIndex(word)
        if (normalized.isEmpty()) return null
        return DictionaryEntryEntity(
            packId = packId,
            word = word,
            normalizedWord = normalized,
            phonetic = phonetic,
            partOfSpeech = partOfSpeech,
            definitionsJson = DictionaryCodec.encodeDefinitions(definitions),
            examplesJson = DictionaryCodec.encodeExamples(examples),
            synonymsJson = DictionaryCodec.encodeSynonyms(synonyms),
            searchText = TextSanitizer.normalizeArabic(
                DictionaryCodec.buildSearchText(definitions, synonyms)
            )
        )
    }

    private suspend fun recordHistoryEntry(entry: DictionaryEntry) {
        val prev = historyDao.getByWord(entry.normalizedWord)
        val firstDef = entry.definitions.firstOrNull()
        historyDao.upsert(
            HistoryEntity(
                normalizedWord = entry.normalizedWord,
                displayWord = entry.word,
                previewArabic = firstDef?.arabic.orEmpty(),
                previewEnglish = firstDef?.english.orEmpty(),
                lastLookedUpAt = System.currentTimeMillis(),
                lookupCount = (prev?.lookupCount ?: 0) + 1
            )
        )
    }

    companion object {
        private val CACHE_PACK_IDS = setOf(
            WiktionaryOnlineService.WIKTIONARY_CACHE_PACK_ID,
            "online_cache_v1"
        )
    }
}
