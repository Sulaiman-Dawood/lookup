package com.lookup.dictionary.ui.popup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lookup.dictionary.R
import com.lookup.dictionary.domain.model.DictionaryEntry
import com.lookup.dictionary.ui.components.AppIcons
import com.lookup.dictionary.ui.components.EntrySenseSection
import com.lookup.dictionary.ui.components.InflectionBanner
import com.lookup.dictionary.ui.components.LtrText
import com.lookup.dictionary.ui.components.RtlArabicText
import com.lookup.dictionary.ui.components.ThesaurusPanel
import com.lookup.dictionary.ui.components.TranslationPanel
import com.lookup.dictionary.ui.components.WordActionButtonsRow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Single-window, GPU-accelerated bottom drawer for instant system text lookups.
 *
 * Gesture tracking runs on the untranslated outer container in pure screen coordinates,
 * eliminating the classic `translationY` local-coordinate feedback loop so the drawer
 * follows your finger 1:1 with true screen velocity and soft spring settling.
 */
@Composable
fun PopupLookupSheet(
    state: PopupUiState,
    onSelectWord: (String) -> Unit,
    onBackWord: () -> Unit,
    onPronounce: () -> Unit,
    onTranslate: () -> Unit,
    onThesaurus: () -> Unit,
    onToggleBookmark: () -> Unit,
    onCopy: () -> Unit,
    onOpenInApp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sheetMaxHeight = maxHeight * 0.92f
        val screenHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val expandedOffset = screenHeightPx * 0.08f
        val peekOffset = screenHeightPx * 0.42f
        val dismissedOffset = screenHeightPx

        var currentOffsetY by remember { mutableFloatStateOf(dismissedOffset) }
        var headerHeightPx by remember { mutableFloatStateOf(with(density) { 140.dp.toPx() }) }
        val animatable = remember { Animatable(dismissedOffset) }
        var settleJob by remember { mutableStateOf<Job?>(null) }
        val listState = rememberLazyListState()

        val softSpring = remember {
            spring<Float>(
                dampingRatio = 0.88f,
                stiffness = 320f
            )
        }

        fun animateToTarget(target: Float, initialVelocity: Float = 0f, dismissAfter: Boolean = false) {
            settleJob?.cancel()
            settleJob = scope.launch {
                animatable.snapTo(currentOffsetY)
                animatable.animateTo(
                    targetValue = target,
                    animationSpec = softSpring,
                    initialVelocity = initialVelocity
                ) {
                    currentOffsetY = value
                }
                currentOffsetY = target
                if (dismissAfter) {
                    onDismiss()
                }
            }
        }

        LaunchedEffect(Unit) {
            animateToTarget(peekOffset)
        }

        fun animateDismiss(velocityY: Float = 0f) {
            settleJob?.cancel()
            settleJob = scope.launch {
                animatable.snapTo(currentOffsetY)
                animatable.animateTo(
                    targetValue = dismissedOffset,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 380f
                    ),
                    initialVelocity = velocityY.coerceAtLeast(0f)
                ) {
                    currentOffsetY = value
                }
                onDismiss()
            }
        }

        fun settleSheet(velocityY: Float) {
            val current = currentOffsetY
            val dismissThreshold = peekOffset + (dismissedOffset - peekOffset) * 0.22f
            val expandThreshold = peekOffset - (peekOffset - expandedOffset) * 0.24f

            val target = when {
                velocityY > 500f -> {
                    if (current < peekOffset - 90f) peekOffset else dismissedOffset
                }
                velocityY < -450f -> expandedOffset
                current > dismissThreshold -> dismissedOffset
                current < expandThreshold -> expandedOffset
                else -> peekOffset
            }

            if (target >= dismissedOffset - 1f) {
                animateDismiss(velocityY)
            } else {
                animateToTarget(target, initialVelocity = velocityY)
            }
        }

        fun applyDragDeltaSync(deltaY: Float) {
            settleJob?.cancel()
            val raw = currentOffsetY + deltaY
            currentOffsetY = if (raw < expandedOffset) {
                expandedOffset - (expandedOffset - raw) * 0.22f
            } else {
                raw.coerceAtMost(dismissedOffset)
            }
        }

        BackHandler {
            if (state.canGoBack) {
                onBackWord()
            } else {
                animateDismiss()
            }
        }

        // Untranslated full-screen gesture host: pure screen coordinates -> 1:1 finger tracking
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(expandedOffset, peekOffset, dismissedOffset) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startPos = down.position
                        val sheetTopAtDown = currentOffsetY

                        // Touch on the scrim above the sheet -> let scrim click handler handle it
                        if (startPos.y < sheetTopAtDown) return@awaitEachGesture

                        val inHeader = startPos.y <= sheetTopAtDown + headerHeightPx
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, startPos)

                        var lastY = startPos.y
                        var isDraggingDrawer = false
                        var decidedNotDrawer = false

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (isDraggingDrawer) {
                                    change.consume()
                                    val velocityY = tracker.calculateVelocity().y
                                    settleSheet(velocityY)
                                }
                                break
                            }

                            val pos = change.position
                            val totalDx = pos.x - startPos.x
                            val totalDy = pos.y - startPos.y
                            val deltaY = pos.y - lastY

                            if (!isDraggingDrawer && !decidedNotDrawer) {
                                val distX = abs(totalDx)
                                val distY = abs(totalDy)
                                if (distX > touchSlop && distX > distY) {
                                    // Horizontal gesture (e.g. scrolling action buttons)
                                    decidedNotDrawer = true
                                } else if (distY > touchSlop) {
                                    val listAtTop = listState.firstVisibleItemIndex == 0 &&
                                        listState.firstVisibleItemScrollOffset == 0
                                    val shouldDragDrawer = when {
                                        inHeader -> true
                                        totalDy > 0f && listAtTop -> true
                                        else -> false
                                    }
                                    if (shouldDragDrawer) {
                                        isDraggingDrawer = true
                                        settleJob?.cancel()
                                        tracker.resetTracking()
                                        tracker.addPosition(change.uptimeMillis, pos)
                                        lastY = pos.y
                                        change.consume()
                                    } else {
                                        decidedNotDrawer = true
                                    }
                                }
                            } else if (isDraggingDrawer) {
                                tracker.addPosition(change.uptimeMillis, pos)
                                if (deltaY != 0f) {
                                    applyDragDeltaSync(deltaY)
                                }
                                lastY = pos.y
                                change.consume()
                            }
                        }
                    }
                }
        ) {
            // Scrim whose alpha smoothly tracks the drawer position on the GPU
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val progress = ((dismissedOffset - currentOffsetY) / (dismissedOffset - expandedOffset))
                            .coerceIn(0f, 1f)
                        alpha = progress * 0.40f
                    }
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { animateDismiss() }
                    )
            )

            // The drawer surface itself, translated purely on the GPU
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sheetMaxHeight)
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = currentOffsetY
                    },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 3.dp,
                shadowElevation = 12.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    // Header + drag handle zone (measured so dragging here always moves the drawer)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                if (size.height > 0) {
                                    headerHeightPx = size.height.toFloat()
                                }
                            }
                    ) {
                        // Tactile drag handle pill
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(4.5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
                            )
                        }

                        val head = state.result?.entries?.firstOrNull()
                        if (!state.isLoading && head != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (state.canGoBack) 8.dp else 20.dp,
                                        end = 20.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.canGoBack) {
                                    IconButton(onClick = onBackWord) {
                                        Icon(
                                            imageVector = AppIcons.ArrowBack,
                                            contentDescription = stringResource(R.string.back),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    LtrText(
                                        text = head.word,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val phonetic = state.phonetic ?: head.phonetic
                                    if (!phonetic.isNullOrBlank()) {
                                        LtrText(
                                            text = phonetic,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = onToggleBookmark) {
                                    Icon(
                                        imageVector = if (state.isBookmarked) AppIcons.BookmarkFilled else AppIcons.BookmarkOutline,
                                        contentDescription = stringResource(
                                            if (state.isBookmarked) R.string.remove_bookmark else R.string.bookmark
                                        ),
                                        tint = if (state.isBookmarked) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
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

                            Spacer(modifier = Modifier.height(8.dp))

                            WordActionButtonsRow(
                                isTranslating = state.isTranslating,
                                isTranslationVisible = state.translation != null,
                                isLoadingThesaurus = state.isLoadingThesaurus,
                                isThesaurusVisible = state.thesaurusVisible,
                                onPronounce = onPronounce,
                                onTranslate = onTranslate,
                                onThesaurus = onThesaurus,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(top = 10.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }

                    // Body content
                    when {
                        state.isLoading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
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
                            val offscreenBottomDp = with(density) {
                                (currentOffsetY - expandedOffset).coerceAtLeast(0f).toDp()
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 12.dp,
                                    bottom = 24.dp + offscreenBottomDp
                                ),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (!result.formOfNote.isNullOrBlank()) {
                                    item(key = "inflection_note") {
                                        InflectionBanner(
                                            resolvedFromWord = result.resolvedFromWord,
                                            formOfNote = result.formOfNote
                                        )
                                    }
                                }

                                if (state.translation != null) {
                                    item(key = "translation_panel") {
                                        TranslationPanel(translation = state.translation)
                                    }
                                } else if (!state.translationError.isNullOrBlank()) {
                                    item(key = "translation_error") {
                                        Text(
                                            text = state.translationError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }

                                if (state.thesaurusVisible && state.thesaurus != null) {
                                    item(key = "thesaurus_panel") {
                                        ThesaurusPanel(
                                            thesaurus = state.thesaurus,
                                            onWordClick = onSelectWord
                                        )
                                    }
                                }

                                itemsIndexed(
                                    items = result.entries,
                                    key = { idx, entry -> "${entry.id}_${entry.partOfSpeech}_$idx" }
                                ) { idx, entry ->
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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

                                item(key = "open_in_app_footer") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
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
                            }
                        }

                        else -> {
                            val sanitized = state.result?.sanitizedQuery.orEmpty().ifBlank { state.rawQuery }
                            val suggestions = state.result?.suggestions.orEmpty()
                            val offscreenBottomDp = with(density) {
                                (currentOffsetY - expandedOffset).coerceAtLeast(0f).toDp()
                            }
                            NotFoundPopupContent(
                                query = sanitized,
                                suggestions = suggestions,
                                state = state,
                                listState = listState,
                                extraBottomPadding = offscreenBottomDp,
                                onPronounce = onPronounce,
                                onTranslate = onTranslate,
                                onSelectSuggestion = onSelectWord,
                                onOpenInApp = { onOpenInApp(sanitized) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotFoundPopupContent(
    query: String,
    suggestions: List<DictionaryEntry>,
    state: PopupUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    extraBottomPadding: androidx.compose.ui.unit.Dp,
    onPronounce: () -> Unit,
    onTranslate: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onOpenInApp: () -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = 24.dp + extraBottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "not_found_header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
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
        }

        if (state.translation != null) {
            item(key = "not_found_translation") {
                TranslationPanel(translation = state.translation)
            }
        } else if (!state.translationError.isNullOrBlank()) {
            item(key = "not_found_translation_error") {
                Text(
                    text = state.translationError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        if (suggestions.isNotEmpty()) {
            item(key = "did_you_mean_label") {
                Text(
                    text = stringResource(R.string.did_you_mean),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            itemsIndexed(
                items = suggestions.take(5),
                key = { idx, item -> "${item.id}_${item.normalizedWord}_$idx" }
            ) { _, item ->
                val def = item.definitions.firstOrNull()
                Column {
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
            item(key = "not_found_subtitle") {
                Text(
                    text = stringResource(R.string.no_results_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "not_found_open_in_app") {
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
}
