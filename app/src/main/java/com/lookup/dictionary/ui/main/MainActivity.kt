package com.lookup.dictionary.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lookup.dictionary.LookUpApplication
import com.lookup.dictionary.R
import com.lookup.dictionary.ui.theme.LookUpTheme

class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as LookUpApplication).container }

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(
            repository = appContainer.repository,
            preferencesStore = appContainer.preferencesStore,
            translationService = appContainer.translationService
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val themeMode by appContainer.preferencesStore.themeMode.collectAsStateWithLifecycle()
            LookUpTheme(themeMode = themeMode) {
                MainApp(
                    viewModel = viewModel,
                    onCopyText = { text -> copyToClipboard(text) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_WORD) {
            val word = intent.getStringExtra(EXTRA_WORD_QUERY).orEmpty()
            if (word.isNotBlank()) {
                viewModel.openWord(word)
            }
        }
    }

    private fun copyToClipboard(text: String) {
        if (text.isBlank()) return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("LookUp Definition", text))
        Toast.makeText(this, getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_OPEN_WORD = "com.lookup.dictionary.ACTION_OPEN_WORD"
        const val EXTRA_WORD_QUERY = "extra_word_query"
    }
}
