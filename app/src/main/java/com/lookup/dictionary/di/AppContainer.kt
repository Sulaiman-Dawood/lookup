package com.lookup.dictionary.di

import android.content.Context
import com.lookup.dictionary.data.local.LookUpDatabase
import com.lookup.dictionary.data.local.PreferencesStore
import com.lookup.dictionary.data.remote.TranslationService
import com.lookup.dictionary.data.repository.DictionaryRepository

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

    val repository: DictionaryRepository by lazy {
        DictionaryRepository(
            context = appContext,
            database = database
        )
    }
}
