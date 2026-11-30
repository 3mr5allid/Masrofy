package com.masroofy.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class TransactionStore(context: Context) : SQLiteOpenHelper(context, "masroofy.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE transactions (key TEXT PRIMARY KEY, sender TEXT, description TEXT, amount REAL, direction TEXT, category TEXT, date INTEGER)")
        db.execSQL("CREATE TABLE settings (name TEXT PRIMARY KEY, value TEXT NOT NULL)")
        db.execSQL("INSERT INTO settings(name,value) VALUES('opening_balance','0')")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun addIfNew(tx: Transaction): Boolean {
        val values = ContentValues().apply {
            put("key", tx.key); put("sender", tx.sender); put("description", tx.description)
            put("amount", tx.amount); put("direction", tx.direction.name); put("category", tx.category); put("date", tx.date)
        }
        return writableDatabase.insertWithOnConflict("transactions", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun all(): List<Transaction> {
        val result = mutableListOf<Transaction>()
        readableDatabase.rawQuery("SELECT key,sender,description,amount,direction,category,date FROM transactions ORDER BY date DESC", null).use { c ->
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
