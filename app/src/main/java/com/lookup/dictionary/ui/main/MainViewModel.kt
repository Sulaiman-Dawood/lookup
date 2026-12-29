package com.lookup.dictionary.ui.main

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lookup.dictionary.data.importer.ImportResult
import com.lookup.dictionary.data.local.PreferencesStore
import com.lookup.dictionary.data.remote.ReaderDictPack
import com.lookup.dictionary.data.remote.TranslateLanguages
import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.repository.DictionaryRepository
import com.lookup.dictionary.data.repository.DownloadStage
import com.lookup.dictionary.domain.model.BookmarkItem
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.DictionaryPack
import com.lookup.dictionary.domain.model.HistoryItem
import com.lookup.dictionary.domain.model.LookupResult
import com.lookup.dictionary.domain.model.ThemeMode
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainDestination {
    HOME,
    SAVED,
    SETTINGS,
    OFFLINE_DICTIONARIES
}

data class WordDetailState(
    val isLoading: Boolean = false,
    val result: LookupResult? = null,
    val isBookmarked: Boolean = false,
    val isTranslating: Boolean = false,
    val translatedText: String? = null,
    val translatedLangName: String? = null,
    val translationError: String? = null
)

data class OfflineDictionariesUiState(
    val activeDownloadPackId: String? = null,
    val downloadStatusText: String? = null,
    val isImportingCustom: Boolean = false,
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false
)

@OptIn(FlowPreview::class)
class MainViewModel(
    private val repository: DictionaryRepository,
    private val preferencesStore: PreferencesStore,
    private val translationService: TranslationService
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

    val themeMode: StateFlow<ThemeMode> = preferencesStore.themeMode
    val translateLang: StateFlow<String> = preferencesStore.translateLang

    val history: StateFlow<List<HistoryItem>> = repository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val bookmarks: StateFlow<List<BookmarkItem>> = repository.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val packs: StateFlow<List<DictionaryPack>> = repository.observePacks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var bookmarkObserverJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureReady()
        }

        viewModelScope.launch {
            _searchQuery
                .debounce(45)
                .distinctUntilChanged()
                .collect { query ->
                    if (query.isBlank()) {
                        _suggestions.value = emptyList()
                    } else {
                        _suggestions.value = repository.searchSuggestions(query, limit = 20)
                    }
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

        _detailState.value = WordDetailState(isLoading = true)
        viewModelScope.launch {
            val result = repository.lookupWord(rawQuery = word, recordHistory = true)
            _detailState.value = WordDetailState(
                isLoading = false,
                result = result
            )
            observeBookmarkForDetail(result.entries.firstOrNull())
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

    fun translateCurrentWord() {
        val current = _detailState.value ?: return
        val head = current.result?.entries?.firstOrNull() ?: return
        if (current.isTranslating) return

        // Toggle off if already translated
        if (current.translatedText != null) {
            _detailState.update {
                it?.copy(translatedText = null, translatedLangName = null, translationError = null)
            }
            return
        }

        val targetCode = preferencesStore.translateLang.value
        val targetLang = TranslateLanguages.byCode(targetCode)
        val firstDef = head.definitions.firstOrNull { !it.context.equals("Etymology", ignoreCase = true) }
        val cleanDef = firstDef?.english
            ?.replace(Regex("\\.mw-parser-output[^{]*\\{[^}]*\\}"), "")
            ?.trim()
            .orEmpty()

        _detailState.update {
            it?.copy(isTranslating = true, translationError = null)
        }
        viewModelScope.launch {
            val wordTrans = translationService.translate(head.word, targetCode)
            val defTrans = if (cleanDef.isNotBlank()) {
                translationService.translate(cleanDef, targetCode)
            } else null

            val combined = buildString {
                if (!wordTrans.isNullOrBlank()) append(wordTrans.trim())
                if (!defTrans.isNullOrBlank() && !defTrans.equals(wordTrans, ignoreCase = true)) {
                    if (isNotEmpty()) append("\n")
                    append(defTrans.trim())
                }
            }.ifBlank { null }

            _detailState.update {
                if (combined != null) {
                    it?.copy(
                        isTranslating = false,
                        translatedText = combined,
                        translatedLangName = targetLang.name,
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
                    is DownloadStage.DownloadingAndIndexing -> {
                        if (stage.indexedEntries > 0) {
                            "Downloading & indexing (${stage.indexedEntries} words)…"
                        } else {
                            "Downloading…"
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
        return buildString {
            append(head.word)
            head.phonetic?.let { append(" ").append(it) }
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
        private val translationService: TranslationService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, preferencesStore, translationService) as T
        }
    }
}
