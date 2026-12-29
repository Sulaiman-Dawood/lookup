package com.lookup.dictionary.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun MainApp(
    viewModel: MainViewModel,
    onCopyText: (String) -> Unit
) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val translateLang by viewModel.translateLang.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val offlineUiState by viewModel.offlineUiState.collectAsStateWithLifecycle()

    BackHandler(enabled = detailState != null || destination != MainDestination.HOME) {
        viewModel.navigateBack()
    }

    if (detailState != null) {
        val activeDetail = detailState!!
        WordDetailScreen(
            state = activeDetail,
            onBack = { viewModel.navigateBackFromDetail() },
            onTranslate = { viewModel.translateCurrentWord() },
            onToggleBookmark = { viewModel.toggleCurrentWordBookmark() },
            onCopy = { onCopyText(viewModel.buildCopyText(activeDetail.result)) },
            onSelectWord = { word -> viewModel.openWord(word, pushCurrentToStack = true) }
        )
        return
    }

    when (destination) {
        MainDestination.HOME -> SearchScreen(
            query = searchQuery,
            suggestions = suggestions,
            recentHistory = history,
            onQueryChange = viewModel::onSearchQueryChange,
            onClearQuery = viewModel::clearSearch,
            onSubmitQuery = { q -> viewModel.openWord(q) },
            onSelectWord = { w -> viewModel.openWord(w) },
            onDeleteHistoryItem = viewModel::removeHistoryItem,
            onClearHistory = viewModel::clearHistory,
            onOpenSaved = { viewModel.navigateTo(MainDestination.SAVED) },
            onOpenSettings = { viewModel.navigateTo(MainDestination.SETTINGS) }
        )

        MainDestination.SAVED -> BookmarksScreen(
            items = bookmarks,
            onBack = { viewModel.navigateBack() },
            onSelectWord = { w -> viewModel.openWord(w) },
            onRemoveBookmark = viewModel::removeBookmark
        )

        MainDestination.SETTINGS -> SettingsScreen(
            themeMode = themeMode,
            translateLangCode = translateLang,
            installedPacksCount = packs.size,
            onBack = { viewModel.navigateBack() },
            onOpenOfflineDictionaries = { viewModel.navigateTo(MainDestination.OFFLINE_DICTIONARIES) },
            onThemeModeChange = viewModel::setThemeMode,
            onTranslateLangChange = viewModel::setTranslateLang,
            onClearCache = viewModel::clearCache
        )

        MainDestination.OFFLINE_DICTIONARIES -> OfflineDictionariesScreen(
            installedPacks = packs,
            uiState = offlineUiState,
            onBack = { viewModel.navigateBack() },
            onDownloadPack = viewModel::downloadReaderDictPack,
            onTogglePack = viewModel::setPackEnabled,
            onDeletePack = viewModel::deletePack,
            onImportUris = viewModel::importCustomFiles,
            onClearFeedback = viewModel::clearFeedback
        )
    }
}
