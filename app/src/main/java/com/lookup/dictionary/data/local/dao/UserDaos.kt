package com.lookup.dictionary.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.lookup.dictionary.data.local.entity.BookmarkEntity
import com.lookup.dictionary.data.local.entity.HistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Query("SELECT * FROM history_entries ORDER BY last_looked_up_at DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history_entries WHERE normalized_word = :normalizedWord LIMIT 1")
    suspend fun getByWord(normalizedWord: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: HistoryEntity)

    @Query("DELETE FROM history_entries WHERE normalized_word = :normalizedWord")
    suspend fun deleteWord(normalizedWord: String)

    @Query("DELETE FROM history_entries")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmark_entries ORDER BY saved_at DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM bookmark_entries WHERE normalized_word = :normalizedWord)")
    fun observeIsBookmarked(normalizedWord: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM bookmark_entries WHERE normalized_word = :normalizedWord)")
    suspend fun isBookmarked(normalizedWord: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: BookmarkEntity)

    @Query("DELETE FROM bookmark_entries WHERE normalized_word = :normalizedWord")
    suspend fun delete(normalizedWord: String)
}
