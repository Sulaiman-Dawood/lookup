package com.lookup.dictionary.di

import android.content.Context
import com.lookup.dictionary.data.local.LookUpDatabase
import com.lookup.dictionary.data.local.PreferencesStore
import com.lookup.dictionary.data.remote.AppUpdateService
import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.remote.WordEnrichmentService
import com.lookup.dictionary.data.repository.DictionaryRepository
import com.lookup.dictionary.ui.util.PronunciationPlayer

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferencesStore: PreferencesStore by lazy {
        PreferencesStore(appContext)
    }

    val database: LookUpDatabase by lazy {
        LookUpDatabase.create(appContext)
    }

    val translationService: TranslationService by lazy {
        TranslationService()
    }

    val wordEnrichmentService: WordEnrichmentService by lazy {
        WordEnrichmentService()
    }

    val appUpdateService: AppUpdateService by lazy {
        AppUpdateService(appContext)
    }

    val pronunciationPlayer: PronunciationPlayer by lazy {
        PronunciationPlayer(appContext)
    }

    val repository: DictionaryRepository by lazy {
        DictionaryRepository(
            context = appContext,
            database = database
        )
    }
}
