package com.lookup.dictionary.ui.popup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lookup.dictionary.LookUpApplication
import com.lookup.dictionary.R
import com.lookup.dictionary.ui.main.MainActivity
import com.lookup.dictionary.ui.theme.LookUpTheme

/**
 * Translucent overlay Activity triggered from Android's system text selection menu
 * (`Intent.ACTION_PROCESS_TEXT`) across browsers, PDF viewers, and messaging apps.
 */
class PopupLookupActivity : ComponentActivity() {

    private val appContainer by lazy { (application as LookUpApplication).container }

    private val viewModel: PopupLookupViewModel by viewModels {
        PopupLookupViewModel.Factory(
            repository = appContainer.repository,
            preferencesStore = appContainer.preferencesStore,
            translationService = appContainer.translationService,
            enrichmentService = appContainer.wordEnrichmentService
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        val selectedText = extractQueryText(intent)
        if (selectedText.isBlank()) {
            finish()
            return
        }
        viewModel.lookup(selectedText)

        setContent {
            val themeMode by appContainer.preferencesStore.themeMode.collectAsStateWithLifecycle()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            LookUpTheme(themeMode = themeMode) {
                PopupLookupSheet(
                    state = state,
                    onSelectWord = { word -> viewModel.lookup(word, pushCurrentToStack = true) },
                    onBackWord = { viewModel.goBack() },
                    onPronounce = {
                        val word = state.result?.entries?.firstOrNull()?.word
                            ?: state.result?.sanitizedQuery
                            ?: state.rawQuery
                        appContainer.pronunciationPlayer.speak(word, state.audioUrl)
                    },
                    onTranslate = { viewModel.translateCurrentWord() },
                    onThesaurus = { viewModel.toggleThesaurus() },
                    onToggleBookmark = { viewModel.toggleBookmark() },
                    onCopy = { copyEntryToClipboard() },
                    onOpenInApp = { word -> openFullEntryInMainApp(word) },
                    onDismiss = { dismissOverlay() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val selectedText = extractQueryText(intent)
        if (selectedText.isNotBlank()) {
            viewModel.lookup(selectedText)
        }
    }

    private fun extractQueryText(intent: Intent?): String {
        if (intent == null) return ""
        val defineText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (!defineText.isNullOrBlank()) return defineText
        return intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
    }

    private fun copyEntryToClipboard() {
        val text = viewModel.buildCopyText()
        if (text.isBlank()) return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("LookUp Definition", text))
        Toast.makeText(this, getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
    }

    private fun openFullEntryInMainApp(word: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_WORD
            putExtra(MainActivity.EXTRA_WORD_QUERY, word)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        startActivity(intent)
        dismissOverlay()
    }

    private fun dismissOverlay() {
        appContainer.pronunciationPlayer.stop()
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        appContainer.pronunciationPlayer.stop()
        super.onDestroy()
    }
}
