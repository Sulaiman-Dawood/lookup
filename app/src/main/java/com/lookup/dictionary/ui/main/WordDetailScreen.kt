package com.lookup.dictionary.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lookup.dictionary.R
import com.lookup.dictionary.ui.components.AppIcons
import com.lookup.dictionary.ui.components.EntrySenseSection
import com.lookup.dictionary.ui.components.InflectionBanner
import com.lookup.dictionary.ui.components.LtrText
import com.lookup.dictionary.ui.components.RtlArabicText
import com.lookup.dictionary.ui.components.ThesaurusPanel
import com.lookup.dictionary.ui.components.TranslationPanel
import com.lookup.dictionary.ui.components.WordActionButtonsRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordDetailScreen(
    state: WordDetailState,
    onBack: () -> Unit,
    onPronounce: () -> Unit,
    onTranslate: () -> Unit,
    onThesaurus: () -> Unit,
    onToggleBookmark: () -> Unit,
    onCopy: () -> Unit,
    onSelectWord: (String) -> Unit
) {
    val entries = state.result?.entries.orEmpty()
    val head = entries.firstOrNull()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                actions = {
                    if (head != null) {
                        IconButton(onClick = onToggleBookmark) {
                            Icon(
                                imageVector = if (state.isBookmarked) AppIcons.BookmarkFilled else AppIcons.BookmarkOutline,
                                contentDescription = stringResource(
                                    if (state.isBookmarked) R.string.remove_bookmark else R.string.bookmark
                                ),
                                tint = if (state.isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = AppIcons.Copy,
                                contentDescription = stringResource(R.string.copy),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            head != null -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "detail_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LtrText(
                                text = head.word,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val phonetic = state.phonetic ?: head.phonetic
                            if (!phonetic.isNullOrBlank()) {
                                LtrText(
                                    text = phonetic,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item(key = "detail_action_buttons") {
                        WordActionButtonsRow(
                            isTranslating = state.isTranslating,
                            isTranslationVisible = state.translation != null,
                            isLoadingThesaurus = state.isLoadingThesaurus,
                            isThesaurusVisible = state.thesaurusVisible,
                            onPronounce = onPronounce,
                            onTranslate = onTranslate,
                            onThesaurus = onThesaurus
                        )
                    }

                    item(key = "detail_divider") {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    val formOfNote = state.result?.formOfNote
                    if (!formOfNote.isNullOrBlank()) {
                        item(key = "detail_inflection_banner") {
                            InflectionBanner(
                                resolvedFromWord = state.result?.resolvedFromWord,
                                formOfNote = formOfNote
                            )
                        }
                    }

                    if (state.translation != null) {
                        item(key = "detail_translation") {
                            TranslationPanel(translation = state.translation)
                        }
                    } else if (!state.translationError.isNullOrBlank()) {
                        item(key = "detail_translation_error") {
                            Text(
                                text = state.translationError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    if (state.thesaurusVisible && state.thesaurus != null) {
                        item(key = "detail_thesaurus") {
                            ThesaurusPanel(
                                thesaurus = state.thesaurus,
                                onWordClick = onSelectWord
                            )
                        }
                    }

                    itemsIndexed(
                        items = entries,
                        key = { idx, entry -> "${entry.id}_${entry.partOfSpeech}_$idx" }
                    ) { idx, entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            EntrySenseSection(
                                entry = entry,
                                compact = false,
                                onSynonymClick = onSelectWord
                            )
                        }
                    }

                    item(key = "detail_bottom_spacer") {
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }

            else -> {
                val query = state.result?.sanitizedQuery.orEmpty()
                val suggestions = state.result?.suggestions.orEmpty()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item(key = "not_found_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.no_results_title),
                                style = MaterialTheme.typography.headlineSmall
                            )
                            if (query.isNotBlank()) {
                                LtrText(
                                    text = "“$query”",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 6.dp)
                                ) {
                                    FilledTonalButton(onClick = onPronounce) {
                                        Icon(
                                            imageVector = AppIcons.VolumeUp,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.pronounce))
                                    }
                                    FilledTonalButton(onClick = onTranslate) {
                                        if (state.isTranslating) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = AppIcons.Translate,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.translate))
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.no_results_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (state.translation != null) {
                        item(key = "not_found_translation") {
                            TranslationPanel(
                                translation = state.translation,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (suggestions.isNotEmpty()) {
                        item(key = "did_you_mean_header") {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.did_you_mean),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                            )
                        }
                        itemsIndexed(
                            items = suggestions,
                            key = { idx, item -> "${item.id}_${item.normalizedWord}_$idx" }
                        ) { _, item ->
                            val def = item.definitions.firstOrNull()
                            Column {
                                ListItem(
                                    modifier = Modifier.clickable { onSelectWord(item.word) },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = { LtrText(text = item.word, style = MaterialTheme.typography.bodyLarge) },
                                    supportingContent = {
                                        if (!def?.arabic.isNullOrBlank()) {
                                            RtlArabicText(
                                                text = def!!.arabic,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        } else if (!def?.english.isNullOrBlank()) {
                                            LtrText(
                                                text = def!!.english,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
