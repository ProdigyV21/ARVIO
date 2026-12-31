package com.arflix.tv.ui.screens.player.dubbing

/**
 * Hebrew writes "you" the same for a man and for a woman, though it is said differently: איתך is
 * itkha to him and itakh to her, עשית is asita and asit. A voice that reads one line on its own
 * takes nearly all of them for a man. The vowel points on the end of the word settle it.
 */
internal object HebrewYou {
    fun said(text: String, listener: DubListener): String {
        val points = if (listener == DubListener.WOMAN) TO_WOMAN else TO_MAN
        return WORD.replace(text) { pointed(it.value, points) }
    }

    private fun pointed(word: String, points: Map<String, String>): String {
        points[word]?.let { return it }
        for (prefix in PREFIXES) {
            if (word.startsWith(prefix)) points[word.substring(prefix.length)]?.let { return prefix + it }
        }
        return word
    }

    private const val SHEVA = "\u05B0"
    private const val HIRIQ = "\u05B4"
    private const val TSERE = "\u05B5"
    private const val SEGOL = "\u05B6"
    private const val PATAH = "\u05B7"
    private const val KAMATZ = "\u05B8"
    private const val HOLAM = "\u05B9"
    private const val DAGESH = "\u05BC"

    /** A whole word, with the points it may have already; such a word is left as it is. */
    private val WORD = Regex("[\u05D0-\u05EA\u05B0-\u05C7]+")
    private val PREFIXES = listOf("וכש", "כש", "וש", "ו", "ש")

    /** Said with -akh to a woman. */
    private val AKH = listOf("אותך", "איתך", "אתך", "שלך")

    /** Said with -ekh to a woman. */
    private val EKH = listOf(
        "בשבילך", "בגללך", "במקומך", "ממך", "אצלך", "לידך", "שלומך", "שמך", "דעתך", "עצמך", "בעצמך", "לעצמך",
    )

    /** Said with -ekha to a man and -ayikh to a woman. */
    private val AYIKH = listOf("אליך", "עליך", "מעליך", "אחריך", "לפניך", "בלעדיך", "לגביך")

    /** What somebody did. Words that are also something else, like אהבת or הצלחת, are not here. */
    private val DID = (
        "עשית אמרת ראית היית הלכת באת רצית חשבת ידעת שמעת הבנת דיברת סיפרת שאלת ענית שכחת זכרת " +
            "קיבלת מצאת נתת הבאת שלחת אכלת שתית ישנת קמת חזרת יצאת הגעת נסעת עזבת עבדת גרת חיכית " +
            "ניסית סיימת בחרת קנית קראת פגשת עזרת פתחת סגרת איבדת הרסת הרגת נפלת ניצחת הפסדת " +
            "שיקרת טעית גילית הראית התכוונת הסתכלת השתנית"
        ).split(' ')

    /** To a man לך may also be "go", which has its own sound, and the voices get both right by themselves. */
    private val TO_MAN: Map<String, String> = buildMap {
        for (word in AKH + EKH) put(word, word.dropLast(1) + SHEVA + "ך" + KAMATZ)
        for (word in AYIKH) put(word, word.dropLast(2) + SEGOL + "יך" + KAMATZ)
        for (word in DID) put(word, word + KAMATZ)
        put("כמוך", "כמו${HOLAM}ך$KAMATZ")
    }

    private val TO_WOMAN: Map<String, String> = buildMap {
        for (word in AKH + "לך") put(word, word.dropLast(1) + KAMATZ + "ך" + SHEVA)
        for (word in EKH) put(word, word.dropLast(1) + TSERE + "ך" + SHEVA)
        for (word in AYIKH) put(word, word.dropLast(2) + PATAH + "י" + HIRIQ + "ך" + SHEVA)
        for (word in DID) put(word, word + SHEVA)
        put("בך", "ב$DAGESH${KAMATZ}ך$SHEVA")
        put("כמוך", "כמו${HOLAM}ך$SHEVA")
    }
}
