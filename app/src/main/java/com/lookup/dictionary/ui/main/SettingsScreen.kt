package com.lookup.dictionary.ui.main

import android.content.Intent
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.lookup.dictionary.BuildConfig
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lookup.dictionary.R
import com.lookup.dictionary.data.remote.TranslateLanguages
import com.lookup.dictionary.domain.model.ThemeMode
import com.lookup.dictionary.ui.components.AppIcons
import com.lookup.dictionary.ui.popup.PopupLookupActivity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    translateLangCode: String,
    installedPacksCount: Int,
    autoUpdateEnabled: Boolean,
    updateUiState: AppUpdateUiState,
    onBack: () -> Unit,
    onOpenOfflineDictionaries: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onTranslateLangChange: (String) -> Unit,
    onAutoUpdateChange: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showTranslateLangPicker by remember { mutableStateOf(false) }

    val selectedTranslateLang = remember(translateLangCode) {
        TranslateLanguages.byCode(translateLangCode)
    }

    val themeOptions = listOf(
        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
        ThemeMode.LIGHT to stringResource(R.string.theme_light),
        ThemeMode.DARK to stringResource(R.string.theme_dark)
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenOfflineDictionaries),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                headlineContent = { Text(stringResource(R.string.offline_dictionaries_title)) },
                supportingContent = if (installedPacksCount > 0) {
                    {
                        Text(
                            text = stringResource(R.string.offline_dictionaries_count, installedPacksCount),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else null
            )

            ListItem(
                modifier = Modifier.clickable { showTranslateLangPicker = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(
                        imageVector = AppIcons.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                headlineContent = { Text(stringResource(R.string.translate_language_title)) },
                supportingContent = {
                    Text(
                        text = selectedTranslateLang.name,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_appearance),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    themeOptions.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = themeOptions.size
                            )
                        ) {
                            Text(label)
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            ListItem(
                modifier = Modifier.clickable { showClearCacheDialog = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(
                        imageVector = AppIcons.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                headlineContent = { Text(stringResource(R.string.clear_cache)) }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Updates section (GitHub Releases auto-update + manual check)
            Text(
                text = stringResource(R.string.updates_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            )

            ListItem(
                modifier = Modifier.clickable { onAutoUpdateChange(!autoUpdateEnabled) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(stringResource(R.string.auto_update_title)) },
                supportingContent = {
                    Text(
                        text = stringResource(R.string.auto_update_subtitle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Switch(
                        checked = autoUpdateEnabled,
                        onCheckedChange = onAutoUpdateChange
                    )
                }
            )

            ListItem(
                modifier = Modifier.clickable(enabled = !updateUiState.isChecking && !updateUiState.isDownloading) {
                    onCheckForUpdates()
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    if (updateUiState.isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = null,
                            tint = if (updateUiState.availableRelease != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                },
                headlineContent = { Text(stringResource(R.string.check_for_updates)) },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val subtitle = when {
                            updateUiState.isChecking -> stringResource(R.string.checking_for_updates)
                            updateUiState.isDownloading -> stringResource(
                                R.string.downloading_update,
                                (updateUiState.downloadProgress * 100).toInt()
                            )
                            !updateUiState.statusMessage.isNullOrBlank() -> updateUiState.statusMessage
                            else -> stringResource(R.string.current_version_label, BuildConfig.VERSION_NAME)
                        }
                        Text(
                            text = subtitle,
                            color = if (updateUiState.isError) {
                                MaterialTheme.colorScheme.error
                            } else if (updateUiState.availableRelease != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        if (updateUiState.isDownloading) {
                            LinearProgressIndicator(
                                progress = { updateUiState.downloadProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_try_popup_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.settings_try_popup_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val sampleText = stringResource(R.string.settings_try_popup_sample)
                val lookupLabel = stringResource(R.string.process_text_lookup_label)
                val textColorArgb = MaterialTheme.colorScheme.onSurface.toArgb()
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        factory = { ctx ->
                            TextView(ctx).apply {
                                setTextIsSelectable(true)
                                isFocusable = true
                                isFocusableInTouchMode = true
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                                setLineSpacing(0f, 1.35f)
                                customSelectionActionModeCallback = object : ActionMode.Callback {
                                    private val lookupItemId = 9001

                                    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean = true

                                    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                                        menu.removeItem(lookupItemId)
                                        val alreadyHasLookup = (0 until menu.size()).any { i ->
                                            menu.getItem(i).title?.toString().equals(lookupLabel, ignoreCase = true)
                                        }
                                        if (alreadyHasLookup) return true
                                        val start = selectionStart.coerceAtLeast(0)
                                        val end = selectionEnd.coerceAtLeast(0)
                                        if (end > start && end <= text.length) {
                                            val selected = text.subSequence(start, end).toString().trim()
                                            if (selected.isNotEmpty() && !selected.any { it.isWhitespace() }) {
                                                menu.add(Menu.NONE, lookupItemId, 0, lookupLabel)
                                                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
                                            }
                                        }
                                        return true
                                    }

                                    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                                        if (item.itemId == lookupItemId) {
                                            val start = selectionStart.coerceAtLeast(0)
                                            val end = selectionEnd.coerceAtLeast(0)
                                            if (end > start && end <= text.length) {
                                                val selected = text.subSequence(start, end).toString().trim()
                                                val intent = Intent(ctx, PopupLookupActivity::class.java).apply {
                                                    action = Intent.ACTION_PROCESS_TEXT
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_PROCESS_TEXT, selected)
                                                }
                                                ctx.startActivity(intent)
                                            }
                                            mode.finish()
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onDestroyActionMode(mode: ActionMode) = Unit
                                }
                            }
                        },
                        update = { tv ->
                            if (tv.text.toString() != sampleText) {
                                tv.text = sampleText
                            }
                            tv.setTextColor(textColorArgb)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showTranslateLangPicker) {
        ModalBottomSheet(onDismissRequest = { showTranslateLangPicker = false }) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.translate_language_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(TranslateLanguages.all, key = { it.code }) { lang ->
                        val isSelected = lang.code.equals(translateLangCode, ignoreCase = true)
                        ListItem(
                            modifier = Modifier.clickable {
                                onTranslateLangChange(lang.code)
                                showTranslateLangPicker = false
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = {
                                Text(
                                    text = lang.name,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            trailingContent = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = AppIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text(stringResource(R.string.clear_cache_confirm_title)) },
            text = { Text(stringResource(R.string.clear_cache_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCacheDialog = false
                        onClearCache()
                    }
                ) {
                    Text(stringResource(R.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
