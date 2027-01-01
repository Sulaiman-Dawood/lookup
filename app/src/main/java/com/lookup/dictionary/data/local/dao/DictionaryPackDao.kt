package com.lookup.dictionary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.lookup.dictionary.data.local.entity.DictionaryPackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DictionaryPackDao {

    @Query("SELECT * FROM dictionary_packs ORDER BY is_built_in DESC, installed_at DESC")
    fun observePacks(): Flow<List<DictionaryPackEntity>>

    @Query("SELECT * FROM dictionary_packs WHERE id = :packId LIMIT 1")
    suspend fun getPack(packId: String): DictionaryPackEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(pack: DictionaryPackEntity)

    @Query("UPDATE dictionary_packs SET entry_count = :entryCount, installed_at = :installedAt WHERE id = :packId")
    suspend fun updateEntryCount(packId: String, entryCount: Int, installedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pack: DictionaryPackEntity)

    @Query("UPDATE dictionary_packs SET is_enabled = :enabled WHERE id = :packId")
    suspend fun setEnabled(packId: String, enabled: Boolean)

    @Query("DELETE FROM dictionary_packs WHERE id = :packId AND is_built_in = 0")
    suspend fun deleteUserPack(packId: String)

    @Query("DELETE FROM dictionary_packs WHERE id = :packId")
    suspend fun deletePackById(packId: String)
}
