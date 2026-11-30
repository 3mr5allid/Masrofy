package com.masroofy.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class TransactionStore(context: Context) : SQLiteOpenHelper(context, "masroofy.db", null, 2) {
    private fun createTransactions(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS transactions (key TEXT PRIMARY KEY, sender TEXT, description TEXT, amount REAL, direction TEXT, category TEXT, date INTEGER)")
    }

    override fun onCreate(db: SQLiteDatabase) {
        createTransactions(db)
        db.execSQL("CREATE TABLE IF NOT EXISTS ignored (key TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE settings (name TEXT PRIMARY KEY, value TEXT NOT NULL)")
        db.execSQL("INSERT INTO settings(name,value) VALUES('opening_balance','0')")
    }

    // v1 -> v2: parser was rewritten, so wrong old rows are dropped and re-imported from the SMS inbox. Opening balance is kept.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("DROP TABLE IF EXISTS transactions")
            createTransactions(db)
            db.execSQL("CREATE TABLE IF NOT EXISTS ignored (key TEXT PRIMARY KEY)")
        }
    }

    fun addIfNew(tx: Transaction): Boolean {
        val values = ContentValues().apply {
            put("key", tx.key); put("sender", tx.sender); put("description", tx.description)
            put("amount", tx.amount); put("direction", tx.direction.name); put("category", tx.category); put("date", tx.date)
        }
        return writableDatabase.insertWithOnConflict("transactions", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    /** Hide a transaction for good (it will not come back on re-import). */
    fun ignore(key: String) {
        val cv = ContentValues().apply { put("key", key) }
        writableDatabase.insertWithOnConflict("ignored", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun all(): List<Transaction> {
        val result = mutableListOf<Transaction>()
        readableDatabase.rawQuery(
            "SELECT key,sender,description,amount,direction,category,date FROM transactions WHERE key NOT IN (SELECT key FROM ignored) ORDER BY date DESC",
            null
        ).use { c ->
            while (c.moveToNext()) result += Transaction(c.getString(0), c.getString(1), c.getString(2), c.getDouble(3), Direction.valueOf(c.getString(4)), c.getString(5), c.getLong(6))
        }
        return result
    }

    fun setOpeningBalance(value: Double) {
        val cv = ContentValues().apply { put("value", value.toString()) }
        writableDatabase.update("settings", cv, "name='opening_balance'", null)
    }

    fun openingBalance(): Double = readableDatabase.rawQuery("SELECT value FROM settings WHERE name='opening_balance'", null).use { c ->
        if (c.moveToFirst()) c.getString(0).toDoubleOrNull() ?: 0.0 else 0.0
    }
}
