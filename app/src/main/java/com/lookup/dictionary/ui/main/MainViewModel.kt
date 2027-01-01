package com.lookup.dictionary.ui.main

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lookup.dictionary.BuildConfig
import com.lookup.dictionary.data.importer.ImportResult
import com.lookup.dictionary.data.local.PreferencesStore
import com.lookup.dictionary.data.remote.AppUpdateService
import com.lookup.dictionary.data.remote.ReaderDictPack
import com.lookup.dictionary.data.remote.ReleaseUpdateInfo
import com.lookup.dictionary.data.remote.ThesaurusResult
import com.lookup.dictionary.data.remote.TranslationResult
import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.remote.UpdateCheckResult
import com.lookup.dictionary.data.remote.WordEnrichmentService
import com.lookup.dictionary.data.repository.DictionaryRepository
import com.lookup.dictionary.data.repository.DownloadStage
import com.lookup.dictionary.domain.model.BookmarkItem
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.DictionaryPack
import com.lookup.dictionary.domain.model.HistoryItem
import com.lookup.dictionary.domain.model.LookupResult
import com.lookup.dictionary.domain.model.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainDestination {
    HOME,
    SAVED,
    SETTINGS,
    OFFLINE_DICTIONARIES
}

@Immutable
data class WordDetailState(
    val isLoading: Boolean = false,
    val result: LookupResult? = null,
    val isBookmarked: Boolean = false,
    val phonetic: String? = null,
    val audioUrl: String? = null,
    val isTranslating: Boolean = false,
    val translation: TranslationResult? = null,
    val translationError: String? = null,
    val isLoadingThesaurus: Boolean = false,
    val thesaurus: ThesaurusResult? = null,
    val thesaurusVisible: Boolean = false
)

@Immutable
data class OfflineDictionariesUiState(
    val activeDownloadPackId: String? = null,
    val downloadStatusText: String? = null,
    val isImportingCustom: Boolean = false,
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false
)

@Immutable
data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val availableRelease: ReleaseUpdateInfo? = null,
    val showUpdateDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: DictionaryRepository,
    private val preferencesStore: PreferencesStore,
    private val translationService: TranslationService,
    private val enrichmentService: WordEnrichmentService,
    private val appUpdateService: AppUpdateService
) : ViewModel() {

    private val _destination = MutableStateFlow(MainDestination.HOME)
    val destination: StateFlow<MainDestination> = _destination.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _suggestions = MutableStateFlow<List<DictionaryEntry>>(emptyList())
    val suggestions: StateFlow<List<DictionaryEntry>> = _suggestions.asStateFlow()

    private val _detailState = MutableStateFlow<WordDetailState?>(null)
    val detailState: StateFlow<WordDetailState?> = _detailState.asStateFlow()

    private val detailHistoryStack = ArrayDeque<String>()

    private val _offlineUiState = MutableStateFlow(OfflineDictionariesUiState())
    val offlineUiState: StateFlow<OfflineDictionariesUiState> = _offlineUiState.asStateFlow()

    private val _updateUiState = MutableStateFlow(AppUpdateUiState())
    val updateUiState: StateFlow<AppUpdateUiState> = _updateUiState.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = preferencesStore.themeMode
    val translateLang: StateFlow<String> = preferencesStore.translateLang
    val autoUpdateEnabled: StateFlow<Boolean> = preferencesStore.autoUpdateEnabled

    val history: StateFlow<List<HistoryItem>> = repository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bookmarks: StateFlow<List<BookmarkItem>> = repository.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val packs: StateFlow<List<DictionaryPack>> = repository.observePacks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var bookmarkObserverJob: Job? = null
    private var openWordJob: Job? = null
    private var pronunciationJob: Job? = null
    private var translateJob: Job? = null
    private var thesaurusJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureReady()
        }

        if (preferencesStore.autoUpdateEnabled.value) {
            val now = System.currentTimeMillis()
            val lastCheck = preferencesStore.getLastUpdateCheckMs()
            if (now - lastCheck >= AUTO_UPDATE_INTERVAL_MS) {
                checkForUpdates(silent = true)
            }
        }

        viewModelScope.launch {
            _searchQuery
                .debounce(150)
                .distinctUntilChanged()
                .flatMapLatest { query ->
                    flow {
                        if (query.isBlank()) {
                            emit(emptyList())
                        } else {
                            emit(repository.searchSuggestions(query, limit = 20))
                        }
                    }
                }
                .collect { results ->
                    _suggestions.value = results
                }
        }
    }

    fun navigateTo(dest: MainDestination) {
        _destination.value = dest
    }

    fun navigateBack(): Boolean {
        if (navigateBackFromDetail()) return true
        return when (_destination.value) {
            MainDestination.OFFLINE_DICTIONARIES -> {
                _destination.value = MainDestination.SETTINGS
                true
            }
            MainDestination.SAVED, MainDestination.SETTINGS -> {
                _destination.value = MainDestination.HOME
                true
            }
            MainDestination.HOME -> false
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _suggestions.value = emptyList()
    }

    fun openWord(word: String, pushCurrentToStack: Boolean = false) {
        val currentWord = _detailState.value?.result?.entries?.firstOrNull()?.word
        if (pushCurrentToStack && !currentWord.isNullOrBlank() && !currentWord.equals(word, ignoreCase = true)) {
            detailHistoryStack.addLast(currentWord)
        } else if (!pushCurrentToStack) {
            detailHistoryStack.clear()
        }

        openWordJob?.cancel()
        pronunciationJob?.cancel()
        translateJob?.cancel()
        thesaurusJob?.cancel()

        _detailState.value = WordDetailState(isLoading = true)
        openWordJob = viewModelScope.launch {
            val result = repository.lookupWord(rawQuery = word, recordHistory = true)
            val head = result.entries.firstOrNull()
            _detailState.value = WordDetailState(
                isLoading = false,
                result = result,
                phonetic = head?.phonetic
            )
            observeBookmarkForDetail(head)

            val wordForPronunciation = head?.word ?: result.sanitizedQuery
            if (wordForPronunciation.isNotBlank()) {
                fetchPronunciationForDetail(wordForPronunciation, head?.phonetic)
            }
        }
    }

    private fun fetchPronunciationForDetail(word: String, existingPhonetic: String?) {
        pronunciationJob?.cancel()
        pronunciationJob = viewModelScope.launch {
            val info = enrichmentService.fetchPronunciation(word)
            _detailState.update { state ->
                state?.copy(
                    phonetic = existingPhonetic?.takeIf { it.isNotBlank() } ?: info.phonetic ?: state.phonetic,
                    audioUrl = info.audioUrl ?: state.audioUrl
                )
            }
        }
    }

    fun navigateBackFromDetail(): Boolean {
        val previous = detailHistoryStack.removeLastOrNull()
        return if (previous != null) {
            openWord(previous, pushCurrentToStack = false)
            true
        } else if (_detailState.value != null) {
            bookmarkObserverJob?.cancel()
            _detailState.value = null
            true
        } else {
            false
        }
    }

    fun toggleCurrentWordBookmark() {
        val entry = _detailState.value?.result?.entries?.firstOrNull() ?: return
        viewModelScope.launch {
            repository.toggleBookmark(entry)
        }
    }

    fun removeBookmark(normalizedWord: String) {
        viewModelScope.launch {
            repository.removeBookmark(normalizedWord)
        }
    }

    fun removeHistoryItem(normalizedWord: String) {
        viewModelScope.launch {
            repository.removeHistoryItem(normalizedWord)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearOnlineCache()
            refreshActiveSearch()
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        preferencesStore.setThemeMode(mode)
    }

    fun setTranslateLang(code: String) {
        preferencesStore.setTranslateLang(code)
    }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        preferencesStore.setAutoUpdateEnabled(enabled)
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (_updateUiState.value.isChecking || _updateUiState.value.isDownloading) return

        if (!silent && _updateUiState.value.availableRelease != null) {
            _updateUiState.update { it.copy(showUpdateDialog = true) }
            return
        }

        _updateUiState.update {
            it.copy(
                isChecking = true,
                statusMessage = if (silent) it.statusMessage else null,
                isError = false
            )
        }

        viewModelScope.launch {
            val result = appUpdateService.checkForUpdate(BuildConfig.VERSION_NAME)
            preferencesStore.setLastUpdateCheckMs(System.currentTimeMillis())

            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateUiState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = result.release,
                            showUpdateDialog = true,
                            statusMessage = "Update available: ${result.release.versionTag}",
                            isError = false
                        )
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    _updateUiState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = null,
                            showUpdateDialog = false,
                            statusMessage = if (silent) null else "Up to date (v${BuildConfig.VERSION_NAME})",
                            isError = false
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updateUiState.update {
                        it.copy(
                            isChecking = false,
                            statusMessage = if (silent) null else result.message,
                            isError = !silent
                        )
                    }
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _updateUiState.update { it.copy(showUpdateDialog = false) }
    }

    fun downloadAndInstallUpdate() {
        val release = _updateUiState.value.availableRelease ?: return
        if (_updateUiState.value.isDownloading) return

        _updateUiState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0f,
                statusMessage = null,
                isError = false
            )
        }

        viewModelScope.launch {
            val result = appUpdateService.downloadApk(release) { progress ->
                _updateUiState.update { it.copy(downloadProgress = progress) }
            }
            result.onSuccess { apkFile ->
                val launched = appUpdateService.launchApkInstaller(apkFile)
                _updateUiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        showUpdateDialog = !launched,
                        statusMessage = if (launched) {
                            "Installer opened for ${release.versionTag}"
                        } else {
                            "Allow installing unknown apps for LookUp, then tap Update again."
                        },
                        isError = false
                    )
                }
            }.onFailure { err ->
                _updateUiState.update {
                    it.copy(
                        isDownloading = false,
                        statusMessage = err.message ?: "Download failed",
                        isError = true
                    )
                }
            }
        }
    }

    fun translateCurrentWord() {
        val current = _detailState.value ?: return
        if (current.isTranslating) return

        // Toggle off if already translated
        if (current.translation != null) {
            _detailState.update {
                it?.copy(translation = null, translationError = null)
            }
            return
        }

        val entries = current.result?.entries.orEmpty()
        val wordToTranslate = entries.firstOrNull()?.word
            ?: current.result?.sanitizedQuery?.takeIf { it.isNotBlank() }
            ?: return

        val defsToTranslate = entries
            .flatMap { it.definitions }
            .filterNot { it.context.equals("Etymology", ignoreCase = true) }
            .map { it.english }
            .filter { it.isNotBlank() }
            .take(4)

        val targetCode = preferencesStore.translateLang.value
        _detailState.update {
            it?.copy(isTranslating = true, translationError = null)
        }

        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            val translated = translationService.translateEntry(
                word = wordToTranslate,
                definitions = defsToTranslate,
                targetLangCode = targetCode
            )
            _detailState.update {
                if (translated != null) {
                    it?.copy(
                        isTranslating = false,
                        translation = translated,
                        translationError = null
                    )
                } else {
                    it?.copy(
                        isTranslating = false,
                        translationError = "Translation unavailable offline"
                    )
                }
            }
        }
    }

    fun toggleThesaurusForDetail() {
        val current = _detailState.value ?: return
        if (current.isLoadingThesaurus) return

        if (current.thesaurusVisible) {
            _detailState.update { it?.copy(thesaurusVisible = false) }
            return
        }

        if (current.thesaurus != null) {
            _detailState.update { it?.copy(thesaurusVisible = true) }
            return
        }

        val entries = current.result?.entries.orEmpty()
        val head = entries.firstOrNull() ?: return
        val localSynonyms = entries.flatMap { it.synonyms }.distinctBy { it.lowercase() }

        _detailState.update { it?.copy(isLoadingThesaurus = true) }
        thesaurusJob?.cancel()
        thesaurusJob = viewModelScope.launch {
            val result = enrichmentService.fetchThesaurus(head.word, localSynonyms)
            _detailState.update {
                it?.copy(
                    isLoadingThesaurus = false,
                    thesaurus = result,
                    thesaurusVisible = true
                )
            }
        }
    }

    fun setPackEnabled(packId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setPackEnabled(packId, enabled)
            refreshActiveSearch()
        }
    }

    fun deletePack(packId: String) {
        viewModelScope.launch {
            repository.deletePack(packId)
            refreshActiveSearch()
        }
    }

    fun downloadReaderDictPack(pack: ReaderDictPack) {
        if (_offlineUiState.value.activeDownloadPackId != null) return
        _offlineUiState.update {
            it.copy(
                activeDownloadPackId = pack.id,
                downloadStatusText = "Connecting to reader.dict…",
                feedbackMessage = null,
                isFeedbackError = false
            )
        }
        viewModelScope.launch {
            val result = repository.downloadReaderDictPack(pack) { stage ->
                val text = when (stage) {
                    is DownloadStage.Downloading -> {
                        if (stage.percent > 0) "Downloading (${stage.percent}%)…" else "Downloading…"
                    }
                    is DownloadStage.Indexing -> {
                        if (stage.indexedEntries > 0) {
                            "Indexing (${stage.indexedEntries} words)…"
                        } else {
                            "Indexing…"
                        }
                    }
                    DownloadStage.OptimizingIndex -> "Finishing offline index…"
                }
                _offlineUiState.update { it.copy(downloadStatusText = text) }
            }

            when (result) {
                is ImportResult.Success -> {
                    _offlineUiState.update {
                        it.copy(
                            activeDownloadPackId = null,
                            downloadStatusText = null,
                            feedbackMessage = "${result.packName} ready offline (${result.entryCount} words)",
                            isFeedbackError = false
                        )
                    }
                    refreshActiveSearch()
                }
                is ImportResult.Error -> {
                    _offlineUiState.update {
                        it.copy(
                            activeDownloadPackId = null,
                            downloadStatusText = null,
                            feedbackMessage = result.message,
                            isFeedbackError = true
                        )
                    }
                }
            }
        }
    }

    fun importCustomFiles(uris: List<Uri>) {
        if (uris.isEmpty() || _offlineUiState.value.isImportingCustom) return
        _offlineUiState.update {
            it.copy(isImportingCustom = true, feedbackMessage = null, isFeedbackError = false)
        }
        viewModelScope.launch {
            when (val res = repository.importDictionaryUris(uris)) {
                is ImportResult.Success -> {
                    _offlineUiState.update {
                        it.copy(
                            isImportingCustom = false,
                            feedbackMessage = "Imported ${res.packName} (${res.entryCount} words)",
                            isFeedbackError = false
                        )
                    }
                    refreshActiveSearch()
                }
                is ImportResult.Error -> {
                    _offlineUiState.update {
                        it.copy(
                            isImportingCustom = false,
                            feedbackMessage = res.message,
                            isFeedbackError = true
                        )
                    }
                }
            }
        }
    }

    fun clearFeedback() {
        _offlineUiState.update { it.copy(feedbackMessage = null) }
    }

    fun buildCopyText(result: LookupResult?): String {
        val entries = result?.entries.orEmpty()
        if (entries.isEmpty()) return result?.sanitizedQuery.orEmpty()
        val head = entries.first()
        val phonetic = _detailState.value?.phonetic ?: head.phonetic
        return buildString {
            append(head.word)
            phonetic?.let { append(" ").append(it) }
            append("\n")
            entries.forEach { e ->
                append("[").append(e.partOfSpeech).append("]\n")
                e.definitions.forEach { d ->
                    if (d.arabic.isNotBlank()) append("• ").append(d.arabic).append("\n")
                    if (d.english.isNotBlank()) append("• ").append(d.english).append("\n")
                }
            }
        }.trim()
    }

    private suspend fun refreshActiveSearch() {
        val q = _searchQuery.value
        if (q.isNotBlank()) {
            _suggestions.value = repository.searchSuggestions(q, limit = 20)
        }
    }

    private fun observeBookmarkForDetail(entry: DictionaryEntry?) {
        bookmarkObserverJob?.cancel()
        if (entry == null) {
            _detailState.update { it?.copy(isBookmarked = false) }
            return
        }
        bookmarkObserverJob = viewModelScope.launch {
            repository.observeIsBookmarked(entry.normalizedWord).collect { saved ->
                _detailState.update { it?.copy(isBookmarked = saved) }
            }
        }
    }

    class Factory(
        private val repository: DictionaryRepository,
        private val preferencesStore: PreferencesStore,
        private val translationService: TranslationService,
        private val enrichmentService: WordEnrichmentService,
        private val appUpdateService: AppUpdateService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                repository = repository,
                preferencesStore = preferencesStore,
                translationService = translationService,
                enrichmentService = enrichmentService,
                appUpdateService = appUpdateService
            ) as T
        }
    }

    companion object {
        private const val AUTO_UPDATE_INTERVAL_MS = 6L * 60L * 60L * 1000L
    }
}
