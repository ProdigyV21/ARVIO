package com.arflix.tv.ui.screens.player.dubbing.local

/**
 * Writes numbers as the Hebrew words they are read as, in the gender of what is counted. Follows
 * the number rules of RenikudPlus (Apache-2.0), whose model has never seen a digit.
 */
internal object HebrewNumbers {
    private enum class Gender { MASC, FEM }

    fun spellOut(text: String): String {
        if (text.none { it.isAsciiDigit() }) return text
        val words = text.split(SPACES).filter { it.isNotEmpty() }
        return words.indices.joinToString(" ") { index ->
            val word = words[index]
            if (word.any { it.isAsciiDigit() }) spellOut(word, words.subList(0, index), words.subList(index + 1, words.size)) else word
        }
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'

    private fun spellOut(word: String, before: List<String>, after: List<String>): String {
        val parts = WORD.matchEntire(word) ?: return digitRuns(word)
        val (prefix, body, end) = parts.destructured
        return prefix + (runCatching { read(body, prefix, before, after) }.getOrNull() ?: return word) + end
    }

    private fun digitRuns(text: String): String = DIGITS.replace(text) { cardinal(it.value.toInt(), Gender.FEM) }

    // ── The words ───────────────────────────────────────────────────────────

    private fun units(n: Int, gender: Gender) = (if (gender == Gender.MASC) MASC_UNITS else FEM_UNITS)[n]

    private fun thousands(n: Int): List<String> = when {
        n == 1 -> listOf("אלף")
        n == 2 -> listOf("אלפיים")
        n in MASC_CONSTRUCT -> listOf(MASC_CONSTRUCT.getValue(n), "אלפים")
        else -> cardinal(n, Gender.MASC).split(" ") + "אלף"
    }

    private fun cardinal(number: Int, gender: Gender, isConstruct: Boolean = false): String {
        if (number == 0) return "אפס"
        if (isConstruct) (if (gender == Gender.MASC) MASC_CONSTRUCT[number] else FEM_CONSTRUCT[number])?.let { return it }
        val groups = ArrayList<List<String>>()
        var n = number
        if (n >= 1_000) {
            groups += thousands(n / 1_000)
            n %= 1_000
        }
        if (n >= 100) {
            groups += HUNDREDS[n / 100 - 1].split(" ")
            n %= 100
        }
        when {
            n >= 20 -> groups += listOfNotNull(TENS[n / 10 - 2], if (n % 10 > 0) "ו" + units(n % 10, gender) else null)
            n >= 11 -> groups += (if (gender == Gender.MASC) MASC_TEENS else FEM_TEENS)[n - 11].split(" ")
            n >= 1 -> groups += listOf(units(n, gender))
        }
        // "And" belongs to the last part, unless that has one already.
        if (groups.size > 1 && groups.last().none { it.startsWith("ו") }) {
            groups[groups.lastIndex] = listOf("ו" + groups.last().first()) + groups.last().drop(1)
        }
        return groups.flatten().joinToString(" ")
    }

    private fun ordinal(n: Int, gender: Gender): String =
        (if (gender == Gender.MASC) MASC_ORDINALS else FEM_ORDINALS).getOrNull(n - 1) ?: cardinal(n, gender)

    private fun digits(text: String): String = text.map { FEM_UNITS[it - '0'] }.joinToString(" ")

    private fun hour(hour: Int): String = cardinal((hour % 24).let { if (it == 0) 12 else if (it > 12) it - 12 else it }, Gender.FEM)

    private fun time(hour: Int, minute: Int): String = when {
        minute == 0 -> hour(hour)
        minute == 15 -> hour(hour) + " ורבע"
        minute == 30 -> hour(hour) + " וחצי"
        minute == 45 -> "רבע ל" + hour(hour + 1)
        minute < 30 -> hour(hour) + " ו" + cardinal(minute, Gender.MASC)
        else -> cardinal(60 - minute, Gender.MASC) + " ל" + hour(hour + 1)
    }

    private fun date(day: Int, month: Int, year: Int?): String =
        cardinal(day, Gender.MASC) + " ב" + MONTHS[month - 1] + if (year == null) "" else " " + cardinal(year, Gender.FEM)

    private fun decimal(whole: String, part: String, gender: Gender): String {
        val n = whole.toInt()
        val wholeGender = if (n == 1) Gender.MASC else Gender.FEM
        return when {
            part == "5" -> if (n == 0) "חצי" else cardinal(n, gender) + " וחצי"
            // As a price is read.
            part.length == 2 -> cardinal(n, wholeGender) + " " + cardinal(part.toInt(), Gender.FEM)
            else -> cardinal(n, wholeGender) + " נקודה " + digits(part)
        }
    }

    // ── What the number is ──────────────────────────────────────────────────

    private fun bare(word: String) = word.trim { it in EDGES }

    private fun withoutPrefix(word: String): String {
        if (word.length <= 3) return word
        return PREFIX.replaceFirst(word, "").takeIf { it.length >= 2 } ?: word
    }

    /** The gender of a counted thing, or null when [text] does not look like one. */
    private fun genderOf(text: String?): Gender? {
        val word = text?.trim { it in NOUN_EDGES }.orEmpty()
        if (word.isEmpty()) return null
        val stem = withoutPrefix(word)
        for (candidate in listOf(word, stem)) {
            NOUNS[candidate]?.let { return it }
            if (candidate in FEM_IM_PLURALS) return Gender.FEM
            if (candidate in MASC_OT_PLURALS) return Gender.MASC
        }
        return when {
            stem.length < 3 -> null
            stem.endsWith("ות") -> Gender.FEM
            stem.endsWith("ים") -> Gender.MASC
            else -> null
        }
    }

    /** A number soon after one of these is read digit by digit. */
    private fun isCode(before: List<String>): Boolean {
        val sinceNumber = before.subList(before.indexOfLast { word -> word.any { it.isAsciiDigit() } } + 1, before.size)
        return sinceNumber.takeLast(3).any { word -> bare(word).let { it in CODE_NOUNS || withoutPrefix(it) in CODE_NOUNS } }
    }

    private fun isMonth(word: String?): Boolean {
        val name = word?.trim { it in ENDINGS } ?: return false
        return name in DAY_CUES || name in MONTHS || (name.isNotEmpty() && name[0] in "בלמה" && name.drop(1) in MONTHS)
    }

    private fun integer(body: String, prefix: String, before: List<String>, after: List<String>): String {
        val n = body.toLong().takeIf { it <= 999_999 }?.toInt()
        val isCode = isCode(before)
        val isRound = n != null && body.length >= 5 && n % 100 == 0 && !isCode
        if (n == null || (body.length >= 5 && !isRound) || (body.length >= 3 && isCode) || (body.length > 1 && body[0] == '0')) return digits(body)
        val previous = before.lastOrNull()?.let(::bare).orEmpty()
        if (previous in YEAR_CUES) return cardinal(n, Gender.FEM)
        if (n in 1..31 && isMonth(after.firstOrNull())) return cardinal(n, Gender.MASC)
        val noun = if (previous in ORDINAL_NOUNS) previous else withoutPrefix(previous)
        if (prefix.endsWith("ה") && n <= 999) return ordinal(n, NOUNS[noun] ?: genderOf(previous) ?: Gender.MASC)
        if (noun in ORDINAL_NOUNS && n in 1..10) return ordinal(n, NOUNS[noun] ?: Gender.MASC)
        genderOf(after.firstOrNull())?.let { return cardinal(n, it, isConstruct = n == 2) }
        val isHour = prefix in HOUR_PREFIXES || previous == "עד" || previous == "ועד" || previous in HOUR_CUES ||
            before.getOrNull(before.size - 2)?.let(::bare) in HOUR_CUES
        if (isHour && n <= 24 && !isCode) return hour(n)
        return cardinal(n, if (n == 1) Gender.MASC else Gender.FEM)
    }

    private fun read(body: String, prefix: String, before: List<String>, after: List<String>): String {
        val next = after.firstOrNull()
        if (body.endsWith("%")) {
            val number = body.dropLast(1).let { if (THOUSANDS.matches(it)) it.replace(",", "") else it }
            val unit = if (next?.trim { it in ENDINGS } in setOf("אחוז", "אחוזים")) "" else " אחוז"
            val dot = number.indexOf('.')
            if (dot >= 0) return decimal(number.substring(0, dot), number.substring(dot + 1), Gender.MASC) + unit
            return cardinal(number.toInt(), Gender.MASC) + unit
        }
        TIME.matchEntire(body)?.let { return time(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        SLASH.matchEntire(body)?.let {
            if (body == "24/7") return "עשרים וארבע שבע"
            val a = it.groupValues[1].toInt()
            val b = it.groupValues[2].toInt()
            FRACTIONS[a to b]?.let { fraction -> return fraction }
            return if (b in 1..12 && a in 1..31) date(a, b, null) else cardinal(a, Gender.FEM) + " " + cardinal(b, Gender.FEM)
        }
        if ('-' in body) hyphenated(body.split("-"))?.let { return it }
        if (THOUSANDS.matches(body)) {
            val n = body.replace(",", "").toLong()
            val gender = genderOf(next) ?: Gender.MASC
            if (n < 1_000_000) return cardinal(n.toInt(), gender)
            val millions = (n / 1_000_000).toInt()
            val rest = (n % 1_000_000).toInt()
            val word = if (millions == 1) "מיליון" else cardinal(millions, Gender.MASC, isConstruct = millions == 2) + " מיליון"
            return if (rest == 0) word else word + " " + cardinal(rest, gender)
        }
        FULL_DATE.matchEntire(body)?.let {
            val (day, month, year) = it.groupValues.drop(1).map(String::toInt)
            if (day in 1..31 && month in 1..12) return date(day, month, year)
        }
        MONTH_YEAR.matchEntire(body)?.let {
            val (month, year) = it.groupValues.drop(1).map(String::toInt)
            if (month in 1..12) return "ב" + MONTHS[month - 1] + " " + cardinal(year, Gender.FEM)
        }
        DECIMAL.matchEntire(body)?.let {
            val (whole, part) = it.destructured
            val isTime = before.lastOrNull()?.let(::bare) in HOUR_CUES
            val isDate = !isTime && prefix in DATE_PREFIXES && part.length <= 2 && part.toInt() in 1..12 && whole.toInt() in 1..31
            if (isDate && genderOf(next) == null) return date(whole.toInt(), part.toInt(), null)
            if (isTime && part.length == 2) return time(whole.toInt(), part.toInt())
            return decimal(whole, part, genderOf(next) ?: Gender.FEM)
        }
        return if (body.all { it.isAsciiDigit() }) integer(body, prefix, before, after) else digitRuns(body)
    }

    /** Telephone numbers and the like, and results of a game; null for anything else. */
    private fun hyphenated(groups: List<String>): String? {
        if (groups.any { group -> group.isEmpty() || !group.all { it.isAsciiDigit() } }) return null
        if (groups.size == 2 && groups.all { it.length <= 2 }) return groups.joinToString(" ") { cardinal(it.toInt(), Gender.FEM) }
        // 1-800-…
        if (groups[0] == "1" && groups[1].length == 3) {
            return (listOf(MASC_UNITS[1]) + groups.drop(1).map { cardinal(it.toInt(), Gender.FEM) }).joinToString(" ")
        }
        return groups.joinToString(" ", transform = ::digits)
    }

    private const val ENDINGS = ".,!?;:\"')]…"
    private const val EDGES = "$ENDINGS-"
    private const val NOUN_EDGES = ".,!?;:\"'()[]—–-"
    private val SPACES = Regex("\\s+")
    private val DIGITS = Regex("[0-9]+")
    /** Letters stuck to the number with or without a hyphen, the number, and what ends the word. */
    private val WORD = Regex("^([\\u0590-\\u05EA\"']{0,4})-?([0-9][0-9.,:/%\\-]*?)([.,!?;:\"')\\]…]*)$")
    private val PREFIX = Regex("^(?:[בכלמשו]?ה|[בכלמשוה])")
    private val THOUSANDS = Regex("[0-9]{1,3}(?:,[0-9]{3})+")
    private val TIME = Regex("([0-9]{1,2}):([0-9]{2})")
    private val SLASH = Regex("([0-9]{1,2})/([0-9]{1,4})")
    private val FULL_DATE = Regex("([0-9]{1,2})\\.([0-9]{1,2})\\.([0-9]{4})")
    private val MONTH_YEAR = Regex("([0-9]{1,2})\\.([0-9]{4})")
    private val DECIMAL = Regex("([0-9]+)\\.([0-9]+)")

    private val HOUR_PREFIXES = setOf("ב", "מ", "ל")
    private val DATE_PREFIXES = setOf("ב", "ל", "ה")

    private fun words(text: String) = text.trimIndent().split(SPACES).filter { it.isNotEmpty() }
    private fun list(text: String) = text.trimIndent().replace('\n', ' ').split(",").map { it.trim() }

    private val MASC_UNITS = list("אפס, אחד, שניים, שלושה, ארבעה, חמישה, שישה, שבעה, שמונה, תשעה, עשרה")
    private val FEM_UNITS = list("אפס, אחת, שתיים, שלוש, ארבע, חמש, שש, שבע, שמונה, תשע, עשר")
    private val MASC_CONSTRUCT = (2..10).zip(list("שני, שלושת, ארבעת, חמשת, ששת, שבעת, שמונת, תשעת, עשרת")).toMap()
    private val FEM_CONSTRUCT = mapOf(2 to "שתי")
    private val MASC_TEENS = list("אחד עשר, שנים עשר, שלושה עשר, ארבעה עשר, חמישה עשר, שישה עשר, שבעה עשר, שמונה עשר, תשעה עשר")
    private val FEM_TEENS = list("אחת עשרה, שתים עשרה, שלוש עשרה, ארבע עשרה, חמש עשרה, שש עשרה, שבע עשרה, שמונה עשרה, תשע עשרה")
    private val TENS = list("עשרים, שלושים, ארבעים, חמישים, שישים, שבעים, שמונים, תשעים")
    private val HUNDREDS = list("מאה, מאתיים, שלוש מאות, ארבע מאות, חמש מאות, שש מאות, שבע מאות, שמונה מאות, תשע מאות")
    private val MASC_ORDINALS = list("ראשון, שני, שלישי, רביעי, חמישי, שישי, שביעי, שמיני, תשיעי, עשירי")
    private val FEM_ORDINALS = list("ראשונה, שנייה, שלישית, רביעית, חמישית, שישית, שביעית, שמינית, תשיעית, עשירית")
    private val MONTHS = list("ינואר, פברואר, מרץ, אפריל, מאי, יוני, יולי, אוגוסט, ספטמבר, אוקטובר, נובמבר, דצמבר")

    private val FRACTIONS = mapOf(
        (1 to 2) to "חצי", (1 to 3) to "שליש", (1 to 4) to "רבע", (2 to 3) to "שני שלישים",
        (3 to 4) to "שלושת רבעי", (1 to 5) to "חמישית", (2 to 5) to "שתי חמישיות",
        (3 to 5) to "שלוש חמישיות", (4 to 5) to "ארבע חמישיות", (1 to 6) to "שישית",
        (1 to 8) to "שמינית", (3 to 8) to "שלוש שמיניות", (1 to 10) to "עשירית",
    )

    /** Feminine in spite of ending in ־ים, and masculine in spite of ־ות. */
    private val FEM_IM_PLURALS = words("שנים נשים מילים ביצים דבורים חיטים תאנים פעמים אבנים עצים יונים צפרניים שעורים").toSet()
    private val MASC_OT_PLURALS = words(
        """שולחנות כיסאות מקומות לילות קולות חלומות רחובות אבות שמות לוחות קירות מטבעות שבועות רעיונות
        חלונות זנבות מזלגות סכינים אריות נכסים""",
    ).toSet()

    private val NOUNS = words(
        """שעה שעות דקה דקות שניה שניות שנה שנות מנה מנות כוס כוסות קומה קומות פעם פעמים בת בנות מעלה מעלות
        טיסה טיסות אישה נשים דירה דירות עונה עונות שורה שורות חנות חנויות מסעדה מסעדות פגישה פגישות
        יחידה יחידות משימה משימות מחברת מחברות מעטפה מעטפות חולצה חולצות מיטה מיטות דלת דלתות רגל רגליים
        יד ידיים עין עיניים אוזן אוזניים עיר ערים ארץ דרך נפש כיתה כיתות אגורה אגורות""",
    ).associateWith { Gender.FEM } + words(
        """שקל שקלים ש"ח דולר דולרים יורו אירו יום ימים ימי חודש חודשים חודשי שבוע שבועות איש אנשים ילד ילדים
        בן בנים חבר חברים עובד עובדים ספר ספרים כלב כלבים חתול חתולים תפוח תפוחים כרטיס כרטיסים מטר מטרים
        קילומטר קילו ליטר מיליון מיליארד אלף אחוז אחוזים מוצר מוצרים משתתף משתתפים בניין בניינים משרד משרדים
        סטודנט סטודנטים דייר דיירים עט עטים מכתב מכתבים כדור כדורים נרשם נרשמים פועל פועלים
        ק"ג ק"מ מ"ר קמ"ש מ"מ ס"מ""",
    ).associateWith { Gender.MASC }

    private val CODE_NOUNS = words(
        """קוד מספר מיקוד סיסמה סיסמא סיומת ברקוד טלפון שלוחה סניף מזהה כרטיס אשראי פוליסה הזמנה משלוח זהות
        ת.ז ת"ז רישיון אימות פנימי סודי סידורי חשאי אישי בנק גישה ז מנעול""",
    ).toSet()
    private val ORDINAL_NOUNS = words("קומה פעם מקום פרק חלק עונה טסט שורה שלב כיתה רבעון סיבוב מחזור").toSet()
    private val HOUR_CUES = words("שעה השעה בשעה לשעה שעון השעון").toSet()
    private val DAY_CUES = words("לחודש בחודש החודש").toSet()
    private val YEAR_CUES = words("שנת בשנת משנת לשנת שנה השנה").toSet()
}
