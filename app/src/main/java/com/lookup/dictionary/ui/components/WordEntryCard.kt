package com.lookup.dictionary.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lookup.dictionary.R
import com.lookup.dictionary.data.remote.ThesaurusResult
import com.lookup.dictionary.data.remote.TranslationResult
import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.domain.model.ExampleSentence
import com.lookup.dictionary.domain.util.TextSanitizer

@Composable
fun LtrText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    maxLines: Int = Int.MAX_VALUE
) {
    Text(
        text = text,
        modifier = modifier,
        style = style.copy(textDirection = TextDirection.Ltr),
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun RtlArabicText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = MaterialTheme.colorScheme.onSurface,
    maxLines: Int = Int.MAX_VALUE
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Text(
            text = text,
            modifier = modifier.fillMaxWidth(),
            style = style.copy(textDirection = TextDirection.Rtl),
            textAlign = TextAlign.Start,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Calm, spacious M3 dictionary sense block: uses typographic hierarchy, spacing,
 * and subtle dividers rather than heavy nested cards.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntrySenseSection(
    entry: DictionaryEntry,
    compact: Boolean,
    onSynonymClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
    ) {
        if (entry.partOfSpeech.isNotBlank() && !entry.partOfSpeech.equals("general", ignoreCase = true)) {
            LtrText(
                text = entry.partOfSpeech.lowercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }

        val regularDefs = remember(entry.definitions) {
            entry.definitions.filterNot { it.context.equals("Etymology", ignoreCase = true) }
        }
        val etymologyDef = remember(entry.definitions) {
            entry.definitions.firstOrNull { it.context.equals("Etymology", ignoreCase = true) }
        }

        val defsToShow = if (compact) regularDefs.take(3) else regularDefs
        defsToShow.forEachIndexed { idx, group ->
            DefinitionGroupBlock(
                index = idx + 1,
                showIndex = defsToShow.size > 1,
                group = group,
                compact = compact
            )
        }

        if (etymologyDef != null && etymologyDef.english.isNotBlank()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                LtrText(
                    text = "Etymology",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
                LtrText(
                    text = etymologyDef.english,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (compact) 3 else Int.MAX_VALUE
                )
            }
        }

        val examplesToShow = if (compact) entry.examples.take(1) else entry.examples
        if (examplesToShow.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                examplesToShow.forEach { ex ->
                    ExampleLine(ex)
                }
            }
        }

        val synonymsToShow = if (compact) entry.synonyms.take(4) else entry.synonyms
        if (synonymsToShow.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                synonymsToShow.forEach { syn ->
                    SuggestionChip(
                        onClick = { onSynonymClick(syn) },
                        label = {
                            LtrText(
                                text = syn,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DefinitionGroupBlock(
    index: Int,
    showIndex: Boolean,
    group: DefinitionGroup,
    compact: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!group.context.isNullOrBlank()) {
            LtrText(
                text = group.context,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (group.arabic.isNotBlank()) {
            RtlArabicText(
                text = group.arabic,
                style = if (compact) {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                },
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (group.english.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                if (showIndex) {
                    LtrText(
                        text = "$index. ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LtrText(
                    text = group.english,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (group.arabic.isNotBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ExampleLine(example: ExampleSentence) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            LtrText(
                text = example.english,
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!example.arabic.isNullOrBlank()) {
                RtlArabicText(
                    text = example.arabic,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun MultiSenseEntriesContent(
    entries: List<DictionaryEntry>,
    compact: Boolean,
    onSynonymClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 20.dp)
    ) {
        entries.forEachIndexed { idx, entry ->
            if (idx > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            EntrySenseSection(
                entry = entry,
                compact = compact,
                onSynonymClick = onSynonymClick
            )
        }
    }
}

@Composable
fun InflectionBanner(
    resolvedFromWord: String?,
    formOfNote: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    ) {
        val label = if (!resolvedFromWord.isNullOrBlank()) {
            "$resolvedFromWord — $formOfNote"
        } else {
            formOfNote
        }
        LtrText(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun WordActionButtonsRow(
    isTranslating: Boolean,
    isTranslationVisible: Boolean,
    isLoadingThesaurus: Boolean,
    isThesaurusVisible: Boolean,
    onPronounce: () -> Unit,
    onTranslate: () -> Unit,
    onThesaurus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionPillButton(
            label = stringResource(R.string.pronounce),
            icon = AppIcons.VolumeUp,
            selected = false,
            isLoading = false,
            onClick = onPronounce,
            modifier = Modifier.weight(1f)
        )
        ActionPillButton(
            label = stringResource(R.string.translate),
            icon = AppIcons.Translate,
            selected = isTranslationVisible,
            isLoading = isTranslating,
            onClick = onTranslate,
            modifier = Modifier.weight(1f)
        )
        ActionPillButton(
            label = stringResource(R.string.thesaurus),
            icon = AppIcons.Thesaurus,
            selected = isThesaurusVisible,
            isLoading = isLoadingThesaurus,
            onClick = onThesaurus,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ActionPillButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }

    Surface(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = contentColor
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = contentColor
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TranslationPanel(
    translation: TranslationResult,
    modifier: Modifier = Modifier
) {
    val displayText = translation.toDisplayText()
    if (displayText.isBlank()) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = translation.targetLangName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            if (translation.translatedWord.isNotBlank()) {
                val headLine = buildString {
                    append(translation.translatedWord)
                    val extras = translation.alternateTranslations
                        .filterNot { it.equals(translation.translatedWord, ignoreCase = true) }
                        .take(4)
                    if (extras.isNotEmpty()) {
                        append("  ·  ")
                        append(extras.joinToString(", "))
                    }
                }
                if (TextSanitizer.containsArabic(headLine)) {
                    RtlArabicText(
                        text = headLine,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    LtrText(
                        text = headLine,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (translation.translatedDefinitions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    translation.translatedDefinitions.forEachIndexed { idx, def ->
                        val line = if (translation.translatedDefinitions.size > 1) {
                            "${idx + 1}. $def"
                        } else {
                            def
                        }
                        if (TextSanitizer.containsArabic(line)) {
                            RtlArabicText(
                                text = line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LtrText(
                                text = line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThesaurusPanel(
    thesaurus: ThesaurusResult,
    onWordClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.thesaurus),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            if (thesaurus.isEmpty) {
                Text(
                    text = stringResource(R.string.no_thesaurus_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                if (thesaurus.synonyms.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.synonyms),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            thesaurus.synonyms.forEach { syn ->
                                SuggestionChip(
                                    onClick = { onWordClick(syn) },
                                    label = {
                                        LtrText(
                                            text = syn,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (thesaurus.antonyms.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.antonyms),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            thesaurus.antonyms.forEach { ant ->
                                SuggestionChip(
                                    onClick = { onWordClick(ant) },
                                    label = {
                                        LtrText(
                                            text = ant,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
