package com.lookup.dictionary.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lookup.dictionary.R

/**
 * Root navigation shell. Each destination collects only the StateFlows it actually displays
 * so updates to unrelated lists (history, bookmarks, offline packs) never trigger full-tree
 * recompositions.
 */
@Composable
fun MainApp(
    viewModel: MainViewModel,
    onCopyText: (String) -> Unit,
    onPronounce: (word: String, audioUrl: String?) -> Unit
) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val updateUiState by viewModel.updateUiState.collectAsStateWithLifecycle()

    BackHandler(enabled = detailState != null || destination != MainDestination.HOME) {
        viewModel.navigateBack()
    }

    if (detailState != null) {
        val activeDetail = detailState!!
        WordDetailScreen(
            state = activeDetail,
            onBack = { viewModel.navigateBackFromDetail() },
            onPronounce = {
                val word = activeDetail.result?.entries?.firstOrNull()?.word
                    ?: activeDetail.result?.sanitizedQuery
                    ?: ""
                if (word.isNotBlank()) {
                    onPronounce(word, activeDetail.audioUrl)
                }
            },
            onTranslate = { viewModel.translateCurrentWord() },
            onThesaurus = { viewModel.toggleThesaurusForDetail() },
            onToggleBookmark = { viewModel.toggleCurrentWordBookmark() },
            onCopy = { onCopyText(viewModel.buildCopyText(activeDetail.result)) },
            onSelectWord = { word -> viewModel.openWord(word, pushCurrentToStack = true) }
        )
    } else {
        when (destination) {
            MainDestination.HOME -> {
                val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
                val history by viewModel.history.collectAsStateWithLifecycle()

                SearchScreen(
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
            }

            MainDestination.SAVED -> {
                val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()

                BookmarksScreen(
                    items = bookmarks,
                    onBack = { viewModel.navigateBack() },
                    onSelectWord = { w -> viewModel.openWord(w) },
                    onRemoveBookmark = viewModel::removeBookmark
                )
            }

            MainDestination.SETTINGS -> {
                val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
                val translateLang by viewModel.translateLang.collectAsStateWithLifecycle()
                val packs by viewModel.packs.collectAsStateWithLifecycle()
                val autoUpdateEnabled by viewModel.autoUpdateEnabled.collectAsStateWithLifecycle()

                SettingsScreen(
                    themeMode = themeMode,
                    translateLangCode = translateLang,
                    installedPacksCount = packs.size,
                    autoUpdateEnabled = autoUpdateEnabled,
                    updateUiState = updateUiState,
                    onBack = { viewModel.navigateBack() },
                    onOpenOfflineDictionaries = { viewModel.navigateTo(MainDestination.OFFLINE_DICTIONARIES) },
                    onThemeModeChange = viewModel::setThemeMode,
                    onTranslateLangChange = viewModel::setTranslateLang,
                    onAutoUpdateChange = viewModel::setAutoUpdateEnabled,
                    onCheckForUpdates = { viewModel.checkForUpdates(silent = false) },
                    onClearCache = viewModel::clearCache
                )
            }

            MainDestination.OFFLINE_DICTIONARIES -> {
                val packs by viewModel.packs.collectAsStateWithLifecycle()
                val offlineUiState by viewModel.offlineUiState.collectAsStateWithLifecycle()

                OfflineDictionariesScreen(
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
    }

    val release = updateUiState.availableRelease
    if (updateUiState.showUpdateDialog && release != null) {
        AlertDialog(
            onDismissRequest = {
                if (!updateUiState.isDownloading) viewModel.dismissUpdateDialog()
            },
            title = {
                Text(stringResource(R.string.update_available_title, release.versionTag))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val notes = release.releaseNotes.ifBlank {
                        stringResource(R.string.update_available_default_body)
                    }
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (updateUiState.isDownloading) {
                        LinearProgressIndicator(
                            progress = { updateUiState.downloadProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = stringResource(
                                R.string.downloading_update,
                                (updateUiState.downloadProgress * 100).toInt()
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (updateUiState.isError) {
                        val errorMsg = updateUiState.statusMessage
                        if (!errorMsg.isNullOrBlank()) {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !updateUiState.isDownloading,
                    onClick = { viewModel.downloadAndInstallUpdate() }
                ) {
                    Text(stringResource(R.string.update_now))
                }
            },
            dismissButton = {
                if (!updateUiState.isDownloading) {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text(stringResource(R.string.later))
                    }
                }
            }
        )
    }
}
