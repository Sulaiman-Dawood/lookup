package com.lookup.dictionary.ui.popup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lookup.dictionary.R
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.util.TextSanitizer
import com.lookup.dictionary.ui.components.AppIcons
import com.lookup.dictionary.ui.components.LtrText
import com.lookup.dictionary.ui.components.MultiSenseEntriesContent
import com.lookup.dictionary.ui.components.RtlArabicText

/**
 * Real Material 3 ModalBottomSheet overlay:
 * - Drag up on the handle to expand for full definitions & etymology
 * - Drag down or tap outside to dismiss
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PopupLookupSheet(
    state: PopupUiState,
    onSelectWord: (String) -> Unit,
    onTranslate: () -> Unit,
    onToggleBookmark: () -> Unit,
    onCopy: () -> Unit,
    onOpenInApp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }

                state.result != null && state.result.entries.isNotEmpty() -> {
                    val result = state.result
                    val head = result.entries.first()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            LtrText(
                                text = head.word,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (!head.phonetic.isNullOrBlank()) {
                                LtrText(
                                    text = head.phonetic,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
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

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!state.translatedText.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (!state.translatedLangName.isNullOrBlank()) {
                                        Text(
                                            text = state.translatedLangName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (TextSanitizer.containsArabic(state.translatedText)) {
                                        RtlArabicText(
                                            text = state.translatedText,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    } else {
                                        LtrText(
                                            text = state.translatedText,
                                            style = MaterialTheme.typography.bodyMedium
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
                            entries = result.entries,
                            compact = false,
                            onSynonymClick = onSelectWord
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilledTonalButton(onClick = { onOpenInApp(head.word) }) {
                            Text(stringResource(R.string.open_in_app))
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = AppIcons.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                else -> {
                    val sanitized = state.result?.sanitizedQuery.orEmpty().ifBlank { state.rawQuery }
                    val suggestions = state.result?.suggestions.orEmpty()
                    NotFoundPopupContent(
                        query = sanitized,
                        suggestions = suggestions,
                        onSelectSuggestion = onSelectWord,
                        onOpenInApp = { onOpenInApp(sanitized) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NotFoundPopupContent(
    query: String,
    suggestions: List<DictionaryEntry>,
    onSelectSuggestion: (String) -> Unit,
    onOpenInApp: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.no_results_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (query.isNotBlank()) {
            LtrText(
                text = "“$query”",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (suggestions.isNotEmpty()) {
            Text(
                text = stringResource(R.string.did_you_mean),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                suggestions.take(5).forEach { item ->
                    val def = item.definitions.firstOrNull()
                    ListItem(
                        modifier = Modifier.clickable { onSelectSuggestion(item.word) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = {
                            LtrText(text = item.word, style = MaterialTheme.typography.bodyLarge)
                        },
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.no_results_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.End
        ) {
            FilledTonalButton(onClick = onOpenInApp) {
                Text(stringResource(R.string.open_in_app))
            }
        }
    }
}
