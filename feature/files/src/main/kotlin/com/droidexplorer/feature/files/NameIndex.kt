package com.droidexplorer.feature.files

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.droidexplorer.storage.api.StorageItem

/**
 * A remembered list of file names, so a search can show results at once while the real scan runs.
 * It fills itself gradually from folders the person opens or searches; nothing is scanned in the background
 * on its own. Everything is best effort: a failing index never breaks browsing or searching.
 */
interface NameIndex {
    /** Remembers [items] as the current content of [folder] (older entries of that folder are dropped). */
    fun replaceFolder(folder: String, items: List<StorageItem>)

    /** Remembered items below [root] that match [query], at most [limit]; may include items deleted since. */
    fun search(root: String, query: SearchQuery, limit: Int): List<StorageItem>

    fun clear()
    fun size(): Long
}

/** The index kept in a small SQLite database inside the app's private storage. */
class SqliteNameIndex(context: Context, private val maxRows: Long = 300_000) : NameIndex {
    private val helper = object : SQLiteOpenHelper(context.applicationContext, "name-index.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE items(path TEXT PRIMARY KEY, parent TEXT NOT NULL, name TEXT NOT NULL, dir INTEGER NOT NULL, size INTEGER NOT NULL, mod INTEGER NOT NULL, hidden INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX items_parent ON items(parent)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS items"); onCreate(db)
        }
    }

    @Synchronized override fun replaceFolder(folder: String, items: List<StorageItem>) {
        try {
            val db = helper.writableDatabase
            if (DatabaseUtilsCount.count(db) > maxRows) { db.delete("items", null, null) } // simplest safe limit: start over
            db.beginTransaction()
            try {
                db.delete("items", "parent = ?", arrayOf(folder))
                val v = ContentValues()
                for (i in items) {
                    v.clear()
                    v.put("path", i.path); v.put("parent", folder); v.put("name", i.name)
                    v.put("dir", if (i.isDirectory) 1 else 0); v.put("size", i.sizeBytes)
                    v.put("mod", i.modifiedMillis); v.put("hidden", if (i.isHidden) 1 else 0)
                    db.insertWithOnConflict("items", null, v, SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized override fun search(root: String, query: SearchQuery, limit: Int): List<StorageItem> {
        val hits = mutableListOf<StorageItem>()
        try {
            val base = root.trimEnd('/')
            // Every path below root starts with "root/": the range from "root/" up to "root0" ('0' follows '/').
            helper.readableDatabase.rawQuery(
                "SELECT path, name, dir, size, mod, hidden FROM items WHERE path > ? AND path < ?",
                arrayOf("$base/", "${base}0"),
            ).use { c ->
                while (c.moveToNext() && hits.size < limit) {
                    val item = StorageItem(c.getString(0), c.getString(1), c.getInt(2) == 1, c.getLong(3), c.getLong(4), c.getInt(5) == 1)
                    if (query.matches(item)) hits += item
                }
            }
        } catch (_: Exception) {
        }
        return hits
    }

    @Synchronized override fun clear() { try { helper.writableDatabase.delete("items", null, null) } catch (_: Exception) {} }

    @Synchronized override fun size(): Long = try { DatabaseUtilsCount.count(helper.readableDatabase) } catch (_: Exception) { 0 }

    private object DatabaseUtilsCount {
        fun count(db: SQLiteDatabase): Long = android.database.DatabaseUtils.queryNumEntries(db, "items")
    }
}
