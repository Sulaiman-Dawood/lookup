package com.lookup.dictionary.data.local

import android.database.sqlite.SQLiteException
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.lookup.dictionary.domain.util.TextSanitizer

/**
 * Manages the external-content SQLite FTS5 virtual table and sync triggers.
 *
 * Uses FTS5 with `unicode61 remove_diacritics 2` and prefix indexing (`prefix='2 3'`)
 * for sub-10ms bilingual search with BM25 relevance ranking.
 * Gracefully falls back to FTS4 if an older API 26-29 OEM SQLite build omits FTS5.
 */
object FtsIndexHelper {

    @Volatile
    var isFts5Supported: Boolean = true
        private set

    fun ensureFtsInitialized(db: SupportSQLiteDatabase) {
        if (ftsTableExists(db)) {
            isFts5Supported = detectExistingFts5(db)
            ensureTriggers(db)
            return
        }

        try {
            createFts5Schema(db)
            isFts5Supported = true
        } catch (_: SQLiteException) {
            dropFtsObjects(db)
            createFts4FallbackSchema(db)
            isFts5Supported = false
        }
    }

    /**
     * Temporarily drops FTS sync triggers before bulk inserting tens of thousands
     * of rows so imports complete in seconds on low-RAM devices.
     */
    fun pauseTriggersForBulkImport(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TRIGGER IF EXISTS dictionary_entries_ai")
        db.execSQL("DROP TRIGGER IF EXISTS dictionary_entries_ad")
        db.execSQL("DROP TRIGGER IF EXISTS dictionary_entries_au")
    }

    /**
     * Reinstalls sync triggers and performs a single fast FTS5/FTS4 rebuild.
     */
    fun resumeTriggersAndRebuild(db: SupportSQLiteDatabase) {
        ensureFtsInitialized(db)
        rebuildFtsIndex(db)
    }

    fun rebuildFtsIndex(db: SupportSQLiteDatabase) {
        try {
            db.execSQL("INSERT INTO dictionary_entries_fts(dictionary_entries_fts) VALUES('rebuild')")
        } catch (_: SQLiteException) {
            dropFtsObjects(db)
            ensureFtsInitialized(db)
            db.execSQL("INSERT INTO dictionary_entries_fts(dictionary_entries_fts) VALUES('rebuild')")
        }
    }

    fun buildRankedSearchQuery(rawQuery: String, limit: Int): SupportSQLiteQuery? {
        val ftsMatch = TextSanitizer.buildFtsMatchQuery(rawQuery)
        if (ftsMatch.isEmpty()) return null
        val normalized = TextSanitizer.normalizeForIndex(rawQuery)
        val prefixLike = "$normalized%"

        return if (isFts5Supported) {
            SimpleSQLiteQuery(
                """
                SELECT e.*
                FROM dictionary_entries e
                INNER JOIN dictionary_entries_fts fts ON e.id = fts.rowid
                INNER JOIN dictionary_packs p ON e.pack_id = p.id
                WHERE p.is_enabled = 1 AND dictionary_entries_fts MATCH ?
                ORDER BY
                    CASE
                        WHEN e.normalized_word = ? THEN 0
                        WHEN e.normalized_word LIKE ? THEN 1
                        ELSE 2
                    END,
                    bm25(dictionary_entries_fts, 10.0, 8.0, 1.0),
                    length(e.word) ASC
                LIMIT ?
                """.trimIndent(),
                arrayOf(ftsMatch, normalized, prefixLike, limit)
            )
        } else {
            SimpleSQLiteQuery(
                """
                SELECT e.*
                FROM dictionary_entries e
                INNER JOIN dictionary_entries_fts fts ON e.id = fts.docid
                INNER JOIN dictionary_packs p ON e.pack_id = p.id
                WHERE p.is_enabled = 1 AND dictionary_entries_fts MATCH ?
                ORDER BY
                    CASE
                        WHEN e.normalized_word = ? THEN 0
                        WHEN e.normalized_word LIKE ? THEN 1
                        ELSE 2
                    END,
                    length(e.word) ASC
                LIMIT ?
                """.trimIndent(),
                arrayOf(ftsMatch, normalized, prefixLike, limit)
            )
        }
    }

    private fun ftsTableExists(db: SupportSQLiteDatabase): Boolean {
        db.query(
            "SELECT name FROM sqlite_master WHERE type='table' AND name='dictionary_entries_fts'"
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    private fun detectExistingFts5(db: SupportSQLiteDatabase): Boolean {
        db.query(
            "SELECT sql FROM sqlite_master WHERE type='table' AND name='dictionary_entries_fts'"
        ).use { cursor ->
            if (!cursor.moveToFirst()) return true
            val sql = cursor.getString(0) ?: return true
            return sql.contains("fts5", ignoreCase = true)
        }
    }

    private fun ensureTriggers(db: SupportSQLiteDatabase) {
        if (isFts5Supported) createFts5Triggers(db) else createFts4Triggers(db)
    }

    private fun createFts5Schema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS dictionary_entries_fts USING fts5(
                word,
                normalized_word,
                search_text,
                content='dictionary_entries',
                content_rowid='id',
                tokenize='unicode61 remove_diacritics 2',
                prefix='2 3'
            )
            """.trimIndent()
        )
        createFts5Triggers(db)
    }

    private fun createFts5Triggers(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS dictionary_entries_ai AFTER INSERT ON dictionary_entries BEGIN
                INSERT INTO dictionary_entries_fts(rowid, word, normalized_word, search_text)
                VALUES (new.id, new.word, new.normalized_word, new.search_text);
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS dictionary_entries_ad AFTER DELETE ON dictionary_entries BEGIN
                INSERT INTO dictionary_entries_fts(dictionary_entries_fts, rowid, word, normalized_word, search_text)
                VALUES ('delete', old.id, old.word, old.normalized_word, old.search_text);
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS dictionary_entries_au AFTER UPDATE ON dictionary_entries BEGIN
                INSERT INTO dictionary_entries_fts(dictionary_entries_fts, rowid, word, normalized_word, search_text)
                VALUES ('delete', old.id, old.word, old.normalized_word, old.search_text);
                INSERT INTO dictionary_entries_fts(rowid, word, normalized_word, search_text)
                VALUES (new.id, new.word, new.normalized_word, new.search_text);
            END
            """.trimIndent()
        )
    }

    private fun createFts4FallbackSchema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS dictionary_entries_fts USING fts4(
                content='dictionary_entries',
                word,
                normalized_word,
                search_text,
                tokenize=unicode61
            )
            """.trimIndent()
        )
        createFts4Triggers(db)
    }

    private fun createFts4Triggers(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS dictionary_entries_ai AFTER INSERT ON dictionary_entries BEGIN
                INSERT INTO dictionary_entries_fts(docid, word, normalized_word, search_text)
                VALUES (new.id, new.word, new.normalized_word, new.search_text);
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS dictionary_entries_ad AFTER DELETE ON dictionary_entries BEGIN
                DELETE FROM dictionary_entries_fts WHERE docid = old.id;
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS dictionary_entries_au AFTER UPDATE ON dictionary_entries BEGIN
                DELETE FROM dictionary_entries_fts WHERE docid = old.id;
                INSERT INTO dictionary_entries_fts(docid, word, normalized_word, search_text)
                VALUES (new.id, new.word, new.normalized_word, new.search_text);
            END
            """.trimIndent()
        )
    }

    private fun dropFtsObjects(db: SupportSQLiteDatabase) {
        pauseTriggersForBulkImport(db)
        db.execSQL("DROP TABLE IF EXISTS dictionary_entries_fts")
    }
}
