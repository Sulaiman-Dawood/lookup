package com.lookup.dictionary.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class DictionaryPack(
    val id: String,
    val name: String,
    val description: String,
    val sourceFormat: String,
    val entryCount: Int,
    val isBuiltIn: Boolean,
    val isEnabled: Boolean,
    val installedAt: Long
)
