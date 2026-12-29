package com.lookup.dictionary.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.lookup.dictionary.domain.util.TextSanitizer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lookup.dictionary.R
import com.lookup.dictionary.ui.components.AppIcons
import com.lookup.dictionary.ui.components.LtrText
import com.lookup.dictionary.ui.components.MultiSenseEntriesContent
import com.lookup.dictionary.ui.components.RtlArabicText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordDetailScreen(
    state: WordDetailState,
    onBack: () -> Unit,
    onTranslate: () -> Unit,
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
                        IconButton(onClick = onTranslate) {
                            if (state.isTranslating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = AppIcons.Translate,
                                    contentDescription = stringResource(R.string.translate),
                                    tint = if (state.translatedText != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Clean typographic header directly on surface (no unnecessary card wrapper)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LtrText(
                            text = head.word,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!head.phonetic.isNullOrBlank()) {
                            LtrText(
                                text = head.phonetic,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (!state.translatedText.isNullOrBlank()) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!state.translatedLangName.isNullOrBlank()) {
                                    Text(
                                        text = state.translatedLangName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (TextSanitizer.containsArabic(state.translatedText)) {
                                    RtlArabicText(
                                        text = state.translatedText,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                } else {
                                    LtrText(
                                        text = state.translatedText,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                    } else if (!state.translationError.isNullOrBlank()) {
                        Text(
                            text = state.translationError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    MultiSenseEntriesContent(
                        entries = entries,
                        compact = false,
                        onSynonymClick = onSelectWord
                    )

                    Spacer(modifier = Modifier.height(32.dp))
                }
            }

            else -> {
                val query = state.result?.sanitizedQuery.orEmpty()
                val suggestions = state.result?.suggestions.orEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                ) {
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
                        }
                        Text(
                            text = stringResource(R.string.no_results_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (suggestions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.did_you_mean),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                        suggestions.forEach { item ->
                            val def = item.definitions.firstOrNull()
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
