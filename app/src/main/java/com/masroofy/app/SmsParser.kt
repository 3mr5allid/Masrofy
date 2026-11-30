package com.masroofy.app

import java.security.MessageDigest
import java.util.Locale

/**
 * Conservative parser. Rules:
 *  - Arabic-Indic digits are normalised.
 *  - Anything that looks like a balance ("الرصيد", "available balance"...) is removed BEFORE looking for the amount.
 *  - The amount must sit next to a currency marker (EGP / LE / جنيه / ج.م) or right after a transaction keyword.
 *  - OTP, declined, failed and promotional messages are ignored.
 */
object SmsParser {
    const val TRANSFER = "تحويل"

    private const val NUM = "(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)"
    private const val CUR = "(?:EGP|E\\.G\\.P\\.?|L\\.E\\.?|LE|جنيه|جنيها|ج\\.م|جم)"

    private val balanceRegex = Regex(
        "(?:available\\s*balance|avail(?:able)?\\.?\\s*bal(?:ance)?\\.?|current\\s*balance|balance|bal\\.|" +
            "الرصيد\\s*(?:المتاح|الحالي|الجديد)?|رصيدك\\s*(?:المتاح|الحالي|الجديد)?|رصيد)" +
            "[^0-9]{0,30}?(?:$CUR)?\\s*:?\\s*$NUM(?:\\s*$CUR(?![\\p{L}]))?",
        RegexOption.IGNORE_CASE
    )
    private val curBefore = Regex("(?<![\\p{L}])$CUR\\s*:?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val curAfter = Regex("(?<![\\d,.])$NUM\\s*$CUR(?![\\p{L}])", RegexOption.IGNORE_CASE)
    private val keywordNum = Regex(
        "(?:خصم|سحب|شراء|ايداع|إيداع|اضافة|إضافة|تحويل|purchase|withdrawal|withdraw|deposit|credited|debited|payment|paid|transfer)" +
            "[^0-9]{0,25}?(?<![\\d,.])$NUM(?![\\d:/\\-])",
        RegexOption.IGNORE_CASE
    )

    private val blocked = listOf(
        "otp", "one time password", "one-time", "verification code", "رمز التحقق", "كود التفعيل", "رمز التفعيل", "كلمة المرور", "password",
        "declined", "rejected", "failed", "unsuccessful", "insufficient", "رفض", "مرفوض", "فشل", "غير ناجح", "غير كاف",
        "offer", "promo", "discount", "عرض", "عروض", "%"
    )
    private val incomeWords = listOf(
        "deposit", "credited", "received", "incoming", "تحويل وارد", "إيداع", "ايداع", "تم إضافة", "تم اضافة", "إضافة", "اضافة", "تم استلام", "استلمت"
    )
    private val expenseWords = listOf(
        "withdraw", "withdrawal", "purchase", "spent", "deduct", "debited", "paid", "payment",
        "خصم", "سحب", "شراء", "تم الخصم", "تحويل صادر", "دفع", "تم دفع"
    )
    private val transferWords = listOf("transfer", "تحويل")

    private fun normalizeDigits(s: String): String = buildString {
        for (ch in s) append(
            when (ch) {
                in '٠'..'٩' -> '0' + (ch - '٠')
                in '۰'..'۹' -> '0' + (ch - '۰')
                '٬' -> ','
                '٫' -> '.'
                else -> ch
            }
        )
    }

    private fun findAmount(text: String): Double? {
        val hits = mutableListOf<Pair<Int, String>>()
        curBefore.findAll(text).forEach { hits += it.range.first to it.groupValues[1] }
        curAfter.findAll(text).forEach { hits += it.range.first to it.groupValues[1] }
        if (hits.isEmpty()) keywordNum.findAll(text).forEach { hits += it.range.first to it.groupValues[1] }
        return hits.minByOrNull { it.first }?.second?.replace(",", "")?.toDoubleOrNull()
    }

    private fun firstIndex(text: String, words: List<String>): Int =
        words.map { text.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: -1

    fun parse(sender: String, body: String, date: Long): Transaction? {
        val text = normalizeDigits(body)
        val lower = text.lowercase(Locale.ROOT)
        if (blocked.any { lower.contains(it) }) return null

        val cleaned = balanceRegex.replace(text, " ")
        val amount = findAmount(cleaned) ?: return null
        if (amount <= 0.0 || amount > 1_000_000.0) return null

        val cleanedLower = cleaned.lowercase(Locale.ROOT)
        val incomeIdx = firstIndex(cleanedLower, incomeWords)
        val expenseIdx = firstIndex(cleanedLower, expenseWords)
        val direction = when {
            incomeIdx < 0 && expenseIdx < 0 -> return null
            expenseIdx < 0 -> Direction.INCOME
            incomeIdx < 0 -> Direction.EXPENSE
            incomeIdx < expenseIdx -> Direction.INCOME
            else -> Direction.EXPENSE
        }
        val category = when {
            transferWords.any { cleanedLower.contains(it) } -> TRANSFER
            listOf("uber", "careem", "taxi", "مواصلات").any { cleanedLower.contains(it) } -> "مواصلات"
            listOf("restaurant", "cafe", "مطعم", "كافيه").any { cleanedLower.contains(it) } -> "أكل ومشروبات"
            listOf("carrefour", "supermarket", "grocery", "سوبر ماركت").any { cleanedLower.contains(it) } -> "مشتريات منزلية"
            else -> if (direction == Direction.INCOME) "دخل" else "مصروفات أخرى"
        }
        val key = sha256("$sender|$date|$body")
        return Transaction(key, sender, body, amount, direction, category, date)
    }

    fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
