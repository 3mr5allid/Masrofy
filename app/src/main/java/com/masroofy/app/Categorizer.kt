package com.masroofy.app

/** Works out WHERE money was spent (merchant) and WHAT it was spent on (category) from the SMS text. */
object Categorizer {
    const val OTHER = "مصروفات أخرى"
    const val PEOPLE = "تحويلات لأشخاص"

    val ALL = listOf(
        "أكل ومشروبات", "مواصلات", "تسوق وبقالة", "فواتير واتصالات",
        "ترفيه واشتراكات", "صحة", "سحب نقدي", PEOPLE, OTHER
    )

    private val stop = "(?=\\s+(?:يوم|في|بتاريخ|الساعه|الساعة|المتاح|للمزيد|رقم|برقم|بالبطاقه|بالبطاقة|on|at|ending|card)(?:\\s|$)|[.،]|$)"
    private val merchantPatterns = listOf(
        Regex("عند(?:\\s+التاجر)?\\s+(.+?)$stop"),
        Regex("(?:إلى|الى)\\s+(?!حسابك|بطاقتك|حسابكم|بطاقتكم)(.+?)$stop"),
        Regex("\\bat\\s+(.+?)$stop", RegexOption.IGNORE_CASE)
    )

    /** Merchant or recipient name, or null when the message doesn't say. */
    fun merchantOf(body: String): String? {
        val text = body.replace(Regex("\\s+"), " ").trim()
        for (p in merchantPatterns) {
            val m = p.find(text)?.groupValues?.get(1)?.trim()
            if (!m.isNullOrEmpty() && m.length >= 2) return m.take(40)
        }
        return null
    }

    /** The user's choice for this merchant, else a keyword guess. Income keeps its own label. */
    fun effective(tx: Transaction, rules: Map<String, String>): String =
        if (tx.direction == Direction.EXPENSE) merchantKey(tx.description)?.let { rules[it] } ?: guess(tx) else tx.category

    fun merchantKey(body: String): String? = merchantOf(body)?.lowercase()

    private val rules = listOf(
        "فواتير واتصالات" to listOf("top up", "topup", "recharge", "etisalat", "vodafone", "orange", "telecom", "fawry", "اتصالات", "فودافون", "اورنج", "شحن", "فوري", "فاتوره", "فواتير", "كهرباء", "مياه", "انترنت", "internet"),
        "مواصلات" to listOf("uber", "careem", "indrive", "swvl", "taxi", "petrol", "misr petroleum", "wataniya", "mobil", "total", "اوبر", "كريم", "بنزين", "محطه", "مترو", "تاكسي"),
        "أكل ومشروبات" to listOf("restaurant", "cafe", "coffee", "starbucks", "mcdonald", "kfc", "pizza", "burger", "hardee", "talabat", "elmenus", "mrsool", "مطعم", "كافيه", "قهوه", "طلبات", "بيتزا", "برجر"),
        "تسوق وبقالة" to listOf("carrefour", "spinneys", "hyper", "supermarket", "market", "mall", "amazon", "noon", "jumia", "shein", "lc waikiki", "defacto", "seoudi", "kazyon", "fresh", "سوبر", "هايبر", "مول", "بقاله", "كارفور", "سوق"),
        "ترفيه واشتراكات" to listOf("netflix", "spotify", "apple", "google", "youtube", "steam", "playstation", "xbox", "shahid", "anghami", "cinema", "vox", "سينما", "شاهد"),
        "صحة" to listOf("pharm", "hospital", "clinic", "lab", "ezaby", "seif", "صيدليه", "مستشفي", "عياده", "معمل", "العزبي", "سيف"),
        "سحب نقدي" to listOf("atm", "cash withdrawal", "سحب نقدي")
    )

    // Latin keywords must start a word ("lab" must not match "available"); Arabic keywords match anywhere.
    private fun hit(text: String, word: String): Boolean =
        if (word.all { it.code < 128 }) Regex("(?<![a-z0-9])" + Regex.escape(word)).containsMatchIn(text)
        else text.contains(word)

    /** Keyword guess. Used when the user hasn't picked a category for this merchant. */
    fun guess(tx: Transaction): String {
        val merchant = merchantOf(tx.description)
        val text = SmsParser.norm(merchant ?: tx.description)
        for ((cat, words) in rules) if (words.any { hit(text, it) }) return cat
        if (tx.category == "تحويل صادر") return PEOPLE
        return OTHER
    }
}
