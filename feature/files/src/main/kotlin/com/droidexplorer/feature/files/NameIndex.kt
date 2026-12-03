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

    /** How much of the area below [root] the index has seen and how old that is; the index never claims more. */
    fun coverage(root: String): IndexCoverage = IndexCoverage()
}

/**
 * What the index honestly knows about an area: [folders] scanned so far, and the oldest and newest scan time of
 * those folders (0 when nothing was scanned). Results may be missing items from folders never scanned,
 * and may include items changed since [oldestScanMillis].
 */
data class IndexCoverage(val folders: Long = 0, val oldestScanMillis: Long = 0, val newestScanMillis: Long = 0)

/** The index kept in a small SQLite database inside the app's private storage. */
class SqliteNameIndex(
    context: Context,
    private val maxRows: Long = 300_000,
    private val now: () -> Long = System::currentTimeMillis,
) : NameIndex {
    private val helper = object : SQLiteOpenHelper(context.applicationContext, "name-index.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE items(path TEXT PRIMARY KEY, parent TEXT NOT NULL, name TEXT NOT NULL, dir INTEGER NOT NULL, size INTEGER NOT NULL, mod INTEGER NOT NULL, hidden INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX items_parent ON items(parent)")
            db.execSQL("CREATE TABLE folders(path TEXT PRIMARY KEY, scanned INTEGER NOT NULL, count INTEGER NOT NULL)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // The index is only a cache, so a new layout simply starts over.
            db.execSQL("DROP TABLE IF EXISTS items"); db.execSQL("DROP TABLE IF EXISTS folders"); onCreate(db)
        }
    }

    @Synchronized override fun replaceFolder(folder: String, items: List<StorageItem>) {
        try {
            val db = helper.writableDatabase
            if (DatabaseUtilsCount.count(db) > maxRows) { db.delete("items", null, null); db.delete("folders", null, null) } // simplest safe limit: start over
            db.beginTransaction()
            try {
                db.delete("items", "parent = ?", arrayOf(folder))
                val f = ContentValues()
                f.put("path", folder); f.put("scanned", now()); f.put("count", items.size)
                db.insertWithOnConflict("folders", null, f, SQLiteDatabase.CONFLICT_REPLACE)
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

    @Synchronized override fun coverage(root: String): IndexCoverage = try {
        val base = root.trimEnd('/')
        // The folder itself, or any folder below it ("root/" up to "root0").
        helper.readableDatabase.rawQuery(
            "SELECT COUNT(*), MIN(scanned), MAX(scanned) FROM folders WHERE path = ? OR (path > ? AND path < ?)",
            arrayOf(root, "$base/", "${base}0"),
        ).use { c -> if (c.moveToFirst() && c.getLong(0) > 0) IndexCoverage(c.getLong(0), c.getLong(1), c.getLong(2)) else IndexCoverage() }
    } catch (_: Exception) { IndexCoverage() }

    @Synchronized override fun clear() {
        try { helper.writableDatabase.let { it.delete("items", null, null); it.delete("folders", null, null) } } catch (_: Exception) {}
    }

    @Synchronized override fun size(): Long = try { DatabaseUtilsCount.count(helper.readableDatabase) } catch (_: Exception) { 0 }

    private object DatabaseUtilsCount {
        fun count(db: SQLiteDatabase): Long = android.database.DatabaseUtils.queryNumEntries(db, "items")
    }
}
