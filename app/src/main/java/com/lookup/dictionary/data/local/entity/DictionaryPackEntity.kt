package com.lookup.dictionary.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.lookup.dictionary.domain.model.DictionaryPack

@Entity(tableName = "dictionary_packs")
data class DictionaryPackEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "source_format")
    val sourceFormat: String,
    @ColumnInfo(name = "entry_count")
    val entryCount: Int,
    @ColumnInfo(name = "is_built_in")
    val isBuiltIn: Boolean,
    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean = true,
    @ColumnInfo(name = "installed_at")
    val installedAt: Long
) {
    fun toDomain(): DictionaryPack = DictionaryPack(
        id = id,
        name = name,
        description = description,
        sourceFormat = sourceFormat,
        entryCount = entryCount,
        isBuiltIn = isBuiltIn,
        isEnabled = isEnabled,
        installedAt = installedAt
    )
}
