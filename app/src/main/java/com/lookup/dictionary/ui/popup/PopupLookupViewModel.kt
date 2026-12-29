package com.lookup.dictionary.ui.popup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lookup.dictionary.data.local.FtsIndexHelper
import com.lookup.dictionary.data.local.PreferencesStore
import com.lookup.dictionary.data.remote.TranslateLanguages
import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.repository.DictionaryRepository
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.LookupResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PopupUiState(
    val isLoading: Boolean = true,
    val rawQuery: String = "",
    val result: LookupResult? = null,
    val isBookmarked: Boolean = false,
    val isFts5Active: Boolean = true,
    val isTranslating: Boolean = false,
    val translatedText: String? = null,
    val translatedLangName: String? = null,
    val translationError: String? = null
)

class PopupLookupViewModel(
    private val repository: DictionaryRepository,
    private val preferencesStore: PreferencesStore,
    private val translationService: TranslationService
) : ViewModel() {

    private val _uiState = MutableStateFlow(PopupUiState())
    val uiState: StateFlow<PopupUiState> = _uiState.asStateFlow()

    private var bookmarkObserverJob: Job? = null

    fun lookup(rawText: String) {
        _uiState.update {
            it.copy(
                isLoading = true,
                rawQuery = rawText,
                isTranslating = false,
                translatedText = null,
                translatedLangName = null,
                translationError = null
            )
        }
        viewModelScope.launch {
            val result = repository.lookupWord(rawText, recordHistory = true)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    result = result,
                    isFts5Active = FtsIndexHelper.isFts5Supported
                )
            }
            val headEntry = result.entries.firstOrNull()
            observeBookmark(headEntry)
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
        val head = current.result?.entries?.firstOrNull() ?: return
        if (current.isTranslating) return

        if (current.translatedText != null) {
            _uiState.update {
                it.copy(translatedText = null, translatedLangName = null, translationError = null)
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

        _uiState.update { it.copy(isTranslating = true, translationError = null) }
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

            _uiState.update {
                if (combined != null) {
                    it.copy(
                        isTranslating = false,
                        translatedText = combined,
                        translatedLangName = targetLang.name,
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

    fun buildCopyText(): String {
        val entries = _uiState.value.result?.entries.orEmpty()
        if (entries.isEmpty()) return _uiState.value.result?.sanitizedQuery.orEmpty()
        val head = entries.first()
        return buildString {
            append(head.word)
            head.phonetic?.let { append(" ").append(it) }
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
        private val translationService: TranslationService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PopupLookupViewModel(repository, preferencesStore, translationService) as T
        }
    }
}
