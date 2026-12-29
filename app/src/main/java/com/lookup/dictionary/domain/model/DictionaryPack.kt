package com.lookup.dictionary.domain.model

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
