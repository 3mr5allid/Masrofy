package com.masroofy.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class TransactionStore(context: Context) : SQLiteOpenHelper(context, "masroofy.db", null, 6) {
    // src: 0 = read from the SMS inbox, 1 = received live by SmsReceiver
    private fun createTransactions(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS transactions (key TEXT PRIMARY KEY, sender TEXT, description TEXT, amount REAL, direction TEXT, category TEXT, date INTEGER, src INTEGER DEFAULT 0)")
    }

    override fun onCreate(db: SQLiteDatabase) {
        createTransactions(db)
        db.execSQL("CREATE TABLE IF NOT EXISTS ignored (key TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE IF NOT EXISTS category_rules (merchant TEXT PRIMARY KEY, category TEXT NOT NULL)")
        db.execSQL("CREATE TABLE settings (name TEXT PRIMARY KEY, value TEXT NOT NULL)")
        db.execSQL("INSERT INTO settings(name,value) VALUES('opening_balance','0')")
    }

    // v<4: parser rules changed, so old rows are dropped and re-imported from the SMS inbox.
    // v<6: adds the `src` column. Opening balance, ignored transactions and category rules are always kept.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 4) {
            db.execSQL("DROP TABLE IF EXISTS transactions")
            createTransactions(db)
        } else if (oldVersion < 6) {
            db.execSQL("ALTER TABLE transactions ADD COLUMN src INTEGER DEFAULT 0")
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS ignored (key TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE IF NOT EXISTS category_rules (merchant TEXT PRIMARY KEY, category TEXT NOT NULL)")
    }

    /**
     * realtime = true when the message just arrived (SmsReceiver). Such rows are marked src=1, and the later inbox
     * import skips an inbox message if the live receiver already stored the same text (timestamps differ slightly).
     */
    fun addIfNew(tx: Transaction, realtime: Boolean = false): Boolean {
        if (!realtime) {
            readableDatabase.rawQuery(
                "SELECT 1 FROM transactions WHERE src=1 AND sender=? AND description=? AND date BETWEEN ? AND ? LIMIT 1",
                arrayOf(tx.sender, tx.description, (tx.date - TWIN_WINDOW).toString(), (tx.date + TWIN_WINDOW).toString())
            ).use { if (it.moveToFirst()) return false }
        }
        val values = ContentValues().apply {
            put("key", tx.key); put("sender", tx.sender); put("description", tx.description)
            put("amount", tx.amount); put("direction", tx.direction.name); put("category", tx.category); put("date", tx.date)
            put("src", if (realtime) 1 else 0)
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

    /** merchant (lowercase) -> category chosen by the user. */
    fun rules(): Map<String, String> {
        val m = mutableMapOf<String, String>()
        readableDatabase.rawQuery("SELECT merchant, category FROM category_rules", null).use { c ->
            while (c.moveToNext()) m[c.getString(0)] = c.getString(1)
        }
        return m
    }

    fun setRule(merchant: String, category: String) {
        val cv = ContentValues().apply { put("merchant", merchant); put("category", category) }
        writableDatabase.insertWithOnConflict("category_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun getSetting(name: String): String? =
        readableDatabase.rawQuery("SELECT value FROM settings WHERE name=?", arrayOf(name)).use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun putSetting(name: String, value: String) {
        val cv = ContentValues().apply { put("name", name); put("value", value) }
        writableDatabase.insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun notificationsEnabled(): Boolean = getSetting("notifications") != "0"
    fun setNotificationsEnabled(on: Boolean) = putSetting("notifications", if (on) "1" else "0")

    fun setOpeningBalance(value: Double) {
        val cv = ContentValues().apply { put("value", value.toString()) }
        writableDatabase.update("settings", cv, "name='opening_balance'", null)
    }

    fun openingBalance(): Double = getSetting("opening_balance")?.toDoubleOrNull() ?: 0.0

    /** Opening balance + all income - all expenses. */
    fun balance(): Double {
        val txs = all()
        return openingBalance() + txs.filter { it.direction == Direction.INCOME }.sumOf { it.amount } -
            txs.filter { it.direction == Direction.EXPENSE }.sumOf { it.amount }
    }

    private companion object { const val TWIN_WINDOW = 10 * 60 * 1000L }
}
