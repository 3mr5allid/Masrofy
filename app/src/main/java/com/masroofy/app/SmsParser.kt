package com.masroofy.app

import java.security.MessageDigest
import java.util.Locale

/**
 * Strict parser. A message is counted ONLY when:
 *  1. it comes from CIB or Al-Ahly (see [allowedSenders]),
 *  2. it contains one of: "تم خصم" (expense), "تم إيداع" / "تم إضافة" (income), "تم تحويل مبلغ" / "تم تنفيذ تحويل"
 *     (transfer: income when it says "على/إلى حسابك/بطاقتك", expense when it says "من حسابك/بطاقتك"),
 *  3. it does NOT look like an OTP / verification message.
 * Balance numbers ("الرصيد ...") are removed before the amount is read.
 */
object SmsParser {
    // Edit these lists to change what is counted. Everything is compared after [norm] (lowercase, hamza/ya/ta-marbuta folded).
    private val allowedSenders = listOf("cib", "ahly", "nbe", "الاهلي")
    private val expensePhrases = listOf("تم خصم", "تم الخصم")
    private val incomePhrases = listOf("تم ايداع", "تم اضافه")
    private val transferPhrases = listOf("تم تحويل مبلغ", "تم تنفيذ تحويل")
    private val incomingHints = listOf("علي حسابك", "الي حسابك", "لحسابك", "في حسابك", "لبطاقتك", "علي بطاقتك", "الي بطاقتك")
    private val outgoingHints = listOf("من حسابك", "من حساب", "من بطاقتك")
    private val otpWords = listOf(
        "otp", "one time", "one-time", "verification", "password",
        "رمز", "كود", "كلمه المرور", "التحقق", "التفعيل"
    )
    private val declinedWords = listOf("declined", "rejected", "failed", "رفض", "مرفوض", "فشل", "غير ناجح", "غير كاف")

    private const val NUM = "(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)"
    private const val CUR = "(?:EGP|E\\.G\\.P\\.?|L\\.E\\.?|LE|جنيه|جنيها|ج\\.م|جم)"

    private val balanceRegex = Regex(
        "(?:available\\s*balance|avail(?:able)?\\.?\\s*bal(?:ance)?\\.?|current\\s*balance|balance|bal\\.|" +
            "الرصيد\\s*(?:المتاح|الحالي|الجديد)?|المتاح|رصيدك\\s*(?:المتاح|الحالي|الجديد)?|رصيد)" +
            "[^0-9]{0,30}?(?:$CUR)?\\s*:?\\s*$NUM(?:\\s*$CUR(?![\\p{L}]))?",
        RegexOption.IGNORE_CASE
    )
    private val curBefore = Regex("(?<![\\p{L}])$CUR\\s*:?\\s*$NUM", RegexOption.IGNORE_CASE)
    private val curAfter = Regex("(?<![\\d,.])$NUM\\s*$CUR(?![\\p{L}])", RegexOption.IGNORE_CASE)
    private val keywordNum = Regex("(?:خصم|ايداع|إيداع|اضافة|إضافة|تحويل مبلغ|مبلغ)[^0-9]{0,25}?(?<![\\d,.])$NUM(?![\\d:/\\-])", RegexOption.IGNORE_CASE)

    fun norm(s: String): String = buildString {
        for (ch in s.lowercase(Locale.ROOT)) {
            when {
                ch == 'أ' || ch == 'إ' || ch == 'آ' -> append('ا')
                ch == 'ى' -> append('ي')
                ch == 'ة' -> append('ه')
                ch in '\u064B'..'\u0652' || ch == 'ـ' -> Unit
                else -> append(ch)
            }
        }
    }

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

    fun parse(sender: String, body: String, date: Long): Transaction? {
        if (allowedSenders.none { norm(sender).contains(it) }) return null

        val text = normalizeDigits(body)
        val n = norm(text)
        if (otpWords.any { n.contains(it) } || declinedWords.any { n.contains(it) }) return null

        // Which of the three message types is it, and where does it appear first?
        val candidates = mutableListOf<Triple<Int, Direction, String?>>()
        expensePhrases.forEach { p -> n.indexOf(p).takeIf { it >= 0 }?.let { candidates += Triple(it, Direction.EXPENSE, null) } }
        incomePhrases.forEach { p -> n.indexOf(p).takeIf { it >= 0 }?.let { candidates += Triple(it, Direction.INCOME, null) } }
        transferPhrases.forEach { p ->
            n.indexOf(p).takeIf { it >= 0 }?.let {
                val incoming = incomingHints.any { h -> n.contains(h) }
                val outgoing = outgoingHints.any { h -> n.contains(h) }
                val dir = if (outgoing && !incoming) Direction.EXPENSE else Direction.INCOME
                candidates += Triple(it, dir, if (dir == Direction.INCOME) "تحويل وارد" else "تحويل صادر")
            }
        }
        val (_, direction, forcedCategory) = candidates.minByOrNull { it.first } ?: return null

        val cleaned = balanceRegex.replace(text, " ")
        val amount = findAmount(cleaned) ?: return null
        if (amount <= 0.0 || amount > 10_000_000.0) return null

        val cn = norm(cleaned)
        val category = forcedCategory ?: when {
            n.contains("تحويل") -> if (direction == Direction.INCOME) "تحويل وارد" else "تحويل صادر"
            direction == Direction.INCOME -> "دخل"
            listOf("uber", "careem", "taxi", "مواصلات").any { cn.contains(it) } -> "مواصلات"
            listOf("restaurant", "cafe", "مطعم", "كافيه").any { cn.contains(it) } -> "أكل ومشروبات"
            listOf("carrefour", "supermarket", "grocery", "سوبر ماركت").any { cn.contains(it) } -> "مشتريات منزلية"
            else -> "مصروفات أخرى"
        }
        val key = sha256("$sender|$date|$body")
        return Transaction(key, sender, body, amount, direction, category, date)
    }

    fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
