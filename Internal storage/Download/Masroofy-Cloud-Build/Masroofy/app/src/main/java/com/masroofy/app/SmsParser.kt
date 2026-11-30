package com.masroofy.app

import java.security.MessageDigest
import java.util.Locale

/** Conservative first-pass parser. Bank-specific formats should be added after testing anonymized samples. */
object SmsParser {
    private val amountRegex = Regex("(?<![\\w])(?:EGP|LE|جنيه|ج\\.م)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)(?:\\s*(?:EGP|LE|جنيه|ج\\.م))?(?![\\w])", RegexOption.IGNORE_CASE)
    private val expenseWords = listOf("withdraw", "withdrawal", "purchase", "spent", "deduct", "خصم", "سحب", "شراء", "تم الخصم")
    private val incomeWords = listOf("deposit", "credited", "received", "تحويل وارد", "إيداع", "تم إضافة", "تم اضافة")
    private val transferWords = listOf("transfer", "تحويل")

    fun parse(sender: String, body: String, date: Long): Transaction? {
        val normalized = body.lowercase(Locale.ROOT)
        // Ignore OTP/security messages; they must never be treated as transactions.
        if (listOf("otp", "one time password", "verification code", "رمز التحقق", "كود التفعيل").any { normalized.contains(it) }) return null
        val matches = amountRegex.findAll(body).toList()
        if (matches.isEmpty()) return null
        val amount = matches.last().groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0.0) return null
        val isIncome = incomeWords.any { normalized.contains(it) }
        val isExpense = expenseWords.any { normalized.contains(it) }
        if (!isIncome && !isExpense) return null
        // If the message says transfer but doesn't clearly indicate incoming/outgoing, skip it for review.
        val direction = if (isIncome && !isExpense) Direction.INCOME else Direction.EXPENSE
        val category = when {
            transferWords.any { normalized.contains(it) } -> "تحويل"
            listOf("uber", "careem", "taxi", "مواصلات").any { normalized.contains(it) } -> "مواصلات"
            listOf("restaurant", "cafe", "مطعم", "كافيه").any { normalized.contains(it) } -> "أكل ومشروبات"
            listOf("carrefour", "supermarket", "grocery", "سوبر ماركت").any { normalized.contains(it) } -> "مشتريات منزلية"
            else -> if (direction == Direction.INCOME) "دخل" else "مصروفات أخرى"
        }
        val key = sha256("$sender|$date|$body")
        return Transaction(key, sender, body, amount, direction, category, date)
    }

    fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
