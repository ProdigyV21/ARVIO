package com.arflix.tv.ui.screens.player.dubbing.local

/** What people say shows in Hebrew whether a man or a woman says it ("אני חושב", "אני חושבת"), and to whom ("אתה", "את חושבת"). */
internal object HebrewSpeaker {
    /** Whether a man (true) or a woman (false) says [text], or null when the words do not tell. */
    fun isMan(text: String): Boolean? {
        val words = WORD.findAll(text).map { it.value }.toList()
        var isMan = false
        var isWoman = false
        for ((index, word) in words.withIndex()) {
            if (word !in I) continue
            val own = next(words, index) ?: continue
            if (own in WOMEN || WOMAN_FORM.matches(own)) isWoman = true
            else if (own in MEN || (MAN_FORM.matches(own) && own !in NOT_MEN)) isMan = true
        }
        return if (isMan == isWoman) null else isMan
    }

    /** Whether [text] is said to a man (true) or to a woman (false), or null when the words do not tell. */
    fun isToMan(text: String): Boolean? {
        val words = WORD.findAll(text).map { it.value }.toList()
        val isMan = words.any { it in TO_MAN }
        val isWoman = words.withIndex().any { (index, word) ->
            word in TO_WOMAN || (word in SHE_OR_THE && next(words, index)?.let { it in WOMEN || it in AFTER_SHE || WOMAN_FORM.matches(it) } == true)
        }
        return if (isMan == isWoman) null else isMan
    }

    /** What comes after the word at [index], but for what may be in between. */
    private fun next(words: List<String>, index: Int): String? =
        words.drop(index + 1).take(MOST_BETWEEN + 1).firstOrNull { it !in BETWEEN }

    private const val MOST_BETWEEN = 3
    private val WORD = Regex("[א-ת]+(?:['\"׳״][א-ת]+)*")
    private val I = setOf("אני", "ואני", "שאני", "כשאני")
    /** "I [really don't] think": what may come in between. */
    private val BETWEEN = words(
        "לא גם כל כך ממש כבר עדיין פשוט באמת רק תמיד אף פעם די מאוד קצת עוד אפילו בדיוק כן כנראה בעצם עכשיו תכף לגמרי " +
            "בהחלט הכי נורא לפעמים בכלל כמעט אולי בטח בדרך אישית",
    )
    private val MEN = words(
        "חושב אוהב יודע הולך עומד מדבר אומר מבקש זוכר כותב קורא שומע יושב לומד עובד נוסע מחפש מספר מתכוון שונא מפחד כועס " +
            "לוקח נותן שואל עוזב נשאר חוזר יוצא נכנס מקבל מאוהב מתחתן מאושר מופתע מודאג מבולבל צוחק פוחד דואג בודק פותח מסוגל " +
            "עוזר סובל חושש משתמש משתתף מצטער מתגעגע מוכרח עובר יורד משחק מסתכל מטפל מנהל נזכר צריך יכול בטוח שמח מוכן עייף " +
            "רעב עצוב חייב חכם טיפש זקן צעיר לחוץ זקוק סבור אבוד נשוי גרוש רווק נרגש לבדו",
    )
    private val WOMEN = words(
        "מדברת מבקשת מחפשת מספרת מפחדת נשארת נכנסת מקבלת מאוהבת מאושרת מופתעת מודאגת מבולבלת מסוגלת משתמשת משתתפת מצטערת " +
            "מוכרחת משחקת מסתכלת מטפלת מנהלת נזכרת צריכה יכולה בטוחה שמחה מוכנה עייפה רעבה עצובה חייבת חכמה טיפשה זקנה צעירה " +
            "לחוצה זקוקה סבורה אבודה נשואה גרושה רווקה נרגשת לבדה",
    )
    /** The ways most verbs go: "חושבת", "מתכוונת", "מרגישה". */
    private val WOMAN_FORM = Regex("[א-ת]ו[א-ת]{2}ת|מת[א-ת]{3,4}ת|מ[א-ת]{1,2}י[א-ת]ה")
    /** "מרגיש", "מאמין". */
    private val MAN_FORM = Regex("מ[א-ת]{1,2}י[א-דו-לנ-שךןף]")
    private val TO_MAN = words("אתה ואתה שאתה כשאתה תן בוא קח תגיד")
    private val TO_WOMAN = words(
        "תני בואי לכי קחי שבי חכי קומי צאי שימי עזבי סלחי תגידי תראי תקשיבי תשמעי תסתכלי תפסיקי תעשי תהיי תזכרי תספרי תבואי תלכי " +
            "תחזרי תישארי תסלחי תירגעי תפתחי תסגרי תעזבי תאמיני תחשבי תדברי תביני תדעי תוכלי תרצי תשבי תחכי תנסי תצאי תיכנסי",
    )
    /** "You" to a woman, but also what comes before "the": "את יודעת", "את הבית". */
    private val SHE_OR_THE = setOf("את", "ואת", "שאת", "כשאת")
    private val AFTER_SHE = words("רוצה רואה עושה באה גרה קונה שותה נראית יפה בסדר כאן פה איתי ואני")
    /** "Kind of", "from a town", "from China". */
    private val NOT_MEN = setOf("מעין", "מעיר", "מסין")

    private fun words(list: String): Set<String> = list.split(' ').toSet()
}
