package com.lookup.dictionary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.lookup.dictionary.data.local.entity.DictionaryEntryEntity

@Dao
interface DictionaryDao {

    @Query(
        """
        SELECT e.* FROM dictionary_entries e
        INNER JOIN dictionary_packs p ON e.pack_id = p.id
        WHERE p.is_enabled = 1 AND e.normalized_word = :normalizedWord
        ORDER BY p.is_built_in DESC, e.id ASC
        """
    )
    suspend fun findExact(normalizedWord: String): List<DictionaryEntryEntity>

    @Query(
        """
        SELECT e.* FROM dictionary_entries e
        INNER JOIN dictionary_packs p ON e.pack_id = p.id
        WHERE p.is_enabled = 1 AND e.normalized_word IN (:normalizedWords)
        ORDER BY p.is_built_in DESC, e.id ASC
        """
    )
    suspend fun findByNormalizedWords(normalizedWords: List<String>): List<DictionaryEntryEntity>

    @Query(
        """
        SELECT e.* FROM dictionary_entries e
        INNER JOIN dictionary_packs p ON e.pack_id = p.id
        WHERE p.is_enabled = 1 AND e.normalized_word LIKE :prefix || '%'
        ORDER BY length(e.word) ASC, e.word ASC
        LIMIT :limit
        """
    )
    suspend fun findPrefixMatches(prefix: String, limit: Int): List<DictionaryEntryEntity>

    @RawQuery
    suspend fun searchFts(query: SupportSQLiteQuery): List<DictionaryEntryEntity>

    @Query(
        """
        SELECT e.* FROM dictionary_entries e
        INNER JOIN dictionary_packs p ON e.pack_id = p.id
        WHERE p.is_enabled = 1
        ORDER BY e.word ASC
        LIMIT :limit
        """
    )
    suspend fun getSampleEntries(limit: Int): List<DictionaryEntryEntity>

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<DictionaryEntryEntity>)

    @Query("DELETE FROM dictionary_entries WHERE pack_id = :packId")
    suspend fun deleteByPack(packId: String)

    @Query("DELETE FROM dictionary_entries WHERE pack_id = :packId AND normalized_word IN (:normalizedWords)")
    suspend fun deleteByPackAndWords(packId: String, normalizedWords: List<String>)
}
