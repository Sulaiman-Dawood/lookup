package com.lookup.dictionary.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lookup.dictionary.data.local.dao.BookmarkDao
import com.lookup.dictionary.data.local.dao.DictionaryDao
import com.lookup.dictionary.data.local.dao.DictionaryPackDao
import com.lookup.dictionary.data.local.dao.HistoryDao
import com.lookup.dictionary.data.local.entity.BookmarkEntity
import com.lookup.dictionary.data.local.entity.DictionaryEntryEntity
import com.lookup.dictionary.data.local.entity.DictionaryPackEntity
import com.lookup.dictionary.data.local.entity.HistoryEntity

@Database(
    entities = [
        DictionaryPackEntity::class,
        DictionaryEntryEntity::class,
        HistoryEntity::class,
        BookmarkEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LookUpDatabase : RoomDatabase() {

    abstract fun dictionaryDao(): DictionaryDao
    abstract fun dictionaryPackDao(): DictionaryPackDao
    abstract fun historyDao(): HistoryDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        private const val DB_NAME = "lookup_dictionary.db"

        fun create(context: Context): LookUpDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                LookUpDatabase::class.java,
                DB_NAME
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        FtsIndexHelper.ensureFtsInitialized(db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        FtsIndexHelper.ensureFtsInitialized(db)
                    }
                })
                .build()
        }
    }
}
