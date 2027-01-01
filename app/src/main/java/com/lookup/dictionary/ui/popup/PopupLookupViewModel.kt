package com.lookup.dictionary.ui.popup

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lookup.dictionary.data.local.FtsIndexHelper
import com.lookup.dictionary.data.local.PreferencesStore
import com.lookup.dictionary.data.remote.ThesaurusResult
import com.lookup.dictionary.data.remote.TranslationResult
import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.remote.WordEnrichmentService
import com.lookup.dictionary.data.repository.DictionaryRepository
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.LookupResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class PopupUiState(
    val isLoading: Boolean = true,
    val rawQuery: String = "",
    val result: LookupResult? = null,
    val isBookmarked: Boolean = false,
    val isFts5Active: Boolean = true,
    val phonetic: String? = null,
    val audioUrl: String? = null,
    val isTranslating: Boolean = false,
    val translation: TranslationResult? = null,
    val translationError: String? = null,
    val isLoadingThesaurus: Boolean = false,
    val thesaurus: ThesaurusResult? = null,
    val thesaurusVisible: Boolean = false,
    val canGoBack: Boolean = false
)

class PopupLookupViewModel(
    private val repository: DictionaryRepository,
    private val preferencesStore: PreferencesStore,
    private val translationService: TranslationService,
    private val enrichmentService: WordEnrichmentService
) : ViewModel() {

    private val _uiState = MutableStateFlow(PopupUiState())
    val uiState: StateFlow<PopupUiState> = _uiState.asStateFlow()

    private var lookupJob: Job? = null
    private var pronunciationJob: Job? = null
    private var translateJob: Job? = null
    private var thesaurusJob: Job? = null
    private var bookmarkObserverJob: Job? = null
    private val historyStack = ArrayDeque<String>()

    fun lookup(rawText: String, pushCurrentToStack: Boolean = false) {
        val currentWord = _uiState.value.result?.entries?.firstOrNull()?.word
            ?: _uiState.value.result?.sanitizedQuery
        if (pushCurrentToStack && !currentWord.isNullOrBlank() && !currentWord.equals(rawText.trim(), ignoreCase = true)) {
            historyStack.addLast(currentWord)
        } else if (!pushCurrentToStack) {
            historyStack.clear()
        }

        lookupInternal(rawText)
    }

    fun goBack(): Boolean {
        val previous = historyStack.removeLastOrNull() ?: return false
        lookupInternal(previous)
        return true
    }

    private fun lookupInternal(rawText: String) {
        lookupJob?.cancel()
        pronunciationJob?.cancel()
        translateJob?.cancel()
        thesaurusJob?.cancel()

        _uiState.update {
            it.copy(
                isLoading = true,
                rawQuery = rawText,
                phonetic = null,
                audioUrl = null,
                isTranslating = false,
                translation = null,
                translationError = null,
                isLoadingThesaurus = false,
                thesaurus = null,
                thesaurusVisible = false,
                canGoBack = historyStack.isNotEmpty()
            )
        }
        lookupJob = viewModelScope.launch {
            val result = repository.lookupWord(rawText, recordHistory = true)
            val headEntry = result.entries.firstOrNull()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    result = result,
                    phonetic = headEntry?.phonetic,
                    isFts5Active = FtsIndexHelper.isFts5Supported
                )
            }
            observeBookmark(headEntry)

            val wordForPronunciation = headEntry?.word ?: result.sanitizedQuery
            if (wordForPronunciation.isNotBlank()) {
                fetchPronunciationAsync(wordForPronunciation, headEntry?.phonetic)
            }
        }
    }

    private fun fetchPronunciationAsync(word: String, existingPhonetic: String?) {
        pronunciationJob?.cancel()
        pronunciationJob = viewModelScope.launch {
            val info = enrichmentService.fetchPronunciation(word)
            _uiState.update { state ->
                state.copy(
                    phonetic = existingPhonetic?.takeIf { it.isNotBlank() } ?: info.phonetic ?: state.phonetic,
                    audioUrl = info.audioUrl ?: state.audioUrl
                )
            }
        }
    }

    fun toggleBookmark() {
        val entry = _uiState.value.result?.entries?.firstOrNull() ?: return
        viewModelScope.launch {
            repository.toggleBookmark(entry)
        }
    }

    fun translateCurrentWord() {
        val current = _uiState.value
        if (current.isTranslating) return

        if (current.translation != null) {
            _uiState.update {
                it.copy(translation = null, translationError = null)
            }
            return
        }

        val entries = current.result?.entries.orEmpty()
        val wordToTranslate = entries.firstOrNull()?.word
            ?: current.result?.sanitizedQuery?.takeIf { it.isNotBlank() }
            ?: current.rawQuery.trim()
        if (wordToTranslate.isBlank()) return

        val defsToTranslate = entries
            .flatMap { it.definitions }
            .filterNot { it.context.equals("Etymology", ignoreCase = true) }
            .map { it.english }
            .filter { it.isNotBlank() }
            .take(4)

        val targetCode = preferencesStore.translateLang.value
        _uiState.update { it.copy(isTranslating = true, translationError = null) }

        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            val translated = translationService.translateEntry(
                word = wordToTranslate,
                definitions = defsToTranslate,
                targetLangCode = targetCode
            )
            _uiState.update {
                if (translated != null) {
                    it.copy(
                        isTranslating = false,
                        translation = translated,
                        translationError = null
                    )
                } else {
                    it.copy(
                        isTranslating = false,
                        translationError = "Translation unavailable offline"
                    )
                }
            }
        }
    }

    fun toggleThesaurus() {
        val current = _uiState.value
        if (current.isLoadingThesaurus) return

        if (current.thesaurusVisible) {
            _uiState.update { it.copy(thesaurusVisible = false) }
            return
        }

        if (current.thesaurus != null) {
            _uiState.update { it.copy(thesaurusVisible = true) }
            return
        }

        val entries = current.result?.entries.orEmpty()
        val head = entries.firstOrNull() ?: return
        val localSynonyms = entries.flatMap { it.synonyms }.distinctBy { it.lowercase() }

        _uiState.update { it.copy(isLoadingThesaurus = true) }
        thesaurusJob?.cancel()
        thesaurusJob = viewModelScope.launch {
            val result = enrichmentService.fetchThesaurus(head.word, localSynonyms)
            _uiState.update {
                it.copy(
                    isLoadingThesaurus = false,
                    thesaurus = result,
                    thesaurusVisible = true
                )
            }
        }
    }

    fun buildCopyText(): String {
        val state = _uiState.value
        val entries = state.result?.entries.orEmpty()
        if (entries.isEmpty()) return state.result?.sanitizedQuery.orEmpty()
        val head = entries.first()
        return buildString {
            append(head.word)
            (state.phonetic ?: head.phonetic)?.let { append(" ").append(it) }
            append("\n")
            entries.forEach { e ->
                append("[").append(e.partOfSpeech).append("]\n")
                e.definitions.forEach { d ->
                    if (d.arabic.isNotBlank()) append("• ").append(d.arabic).append("\n")
                    if (d.english.isNotBlank()) append("  ").append(d.english).append("\n")
                }
            }
        }.trim()
    }

    private fun observeBookmark(entry: DictionaryEntry?) {
        bookmarkObserverJob?.cancel()
        if (entry == null) {
            _uiState.update { it.copy(isBookmarked = false) }
            return
        }
        bookmarkObserverJob = viewModelScope.launch {
            repository.observeIsBookmarked(entry.normalizedWord).collect { saved ->
                _uiState.update { it.copy(isBookmarked = saved) }
            }
        }
    }

    class Factory(
        private val repository: DictionaryRepository,
        private val preferencesStore: PreferencesStore,
        private val translationService: TranslationService,
        private val enrichmentService: WordEnrichmentService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PopupLookupViewModel(
                repository = repository,
                preferencesStore = preferencesStore,
                translationService = translationService,
                enrichmentService = enrichmentService
            ) as T
        }
    }
}
