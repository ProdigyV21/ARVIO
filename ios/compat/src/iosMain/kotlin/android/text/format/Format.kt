@file:Suppress("unused")
package android.text.format
import android.content.Context
import java.util.Calendar
import java.util.Date
import java.util.Locale
import platform.Foundation.*
private fun ns(ms: Long) = NSDate(timeIntervalSinceReferenceDate = ms / 1000.0 - 978307200.0)
private fun nsl(c: Context?) = NSLocale((c?.resources?.configuration?.locale ?: Locale.getDefault()).toLanguageTag())
object Formatter { private fun f(c: Context?, n: Long, short: Boolean): String { var v = kotlin.math.abs(n).toDouble(); var u = "B"; for (x in listOf("kB", "MB", "GB", "TB", "PB")) if (v > 900) { v /= 1000; u = x }; val d = if (u == "B") 0 else if (v < 1) 2 else if (v < 10) (if (short) 1 else 2) else if (v < 100) (if (short) 0 else 2) else 0; return (if (n < 0) "-" else "") + String.format(c?.resources?.configuration?.locale ?: Locale.getDefault(), "%.${d}f", v) + " " + u }; fun formatFileSize(c: Context?, n: Long) = f(c, n, false); fun formatShortFileSize(c: Context?, n: Long) = f(c, n, true); fun formatIpAddress(i: Int) = (0..3).joinToString(".") { (i shr (8 * it) and 255).toString() } }
object DateFormat {
    /** The device's own choice of 12 or 24 hours. */
    fun is24HourFormat(c: Context?): Boolean = NSDateFormatter.dateFormatFromTemplate("j", 0u, NSLocale.currentLocale)?.contains("a") != true
    fun getBestDateTimePattern(l: Locale, s: String): String = (NSDateFormatter.dateFormatFromTemplate(s, 0u, NSLocale(l.toLanguageTag())) ?: s).replace('\u202f', ' ')
    fun getTimeFormat(c: Context): java.text.DateFormat = java.text.SimpleDateFormat(getBestDateTimePattern(c.resources.configuration.locale, if (is24HourFormat(c)) "Hm" else "hm"), c.resources.configuration.locale)
    fun getDateFormat(c: Context): java.text.DateFormat = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, c.resources.configuration.locale)
    fun getMediumDateFormat(c: Context): java.text.DateFormat = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, c.resources.configuration.locale)
    fun getLongDateFormat(c: Context): java.text.DateFormat = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, c.resources.configuration.locale)
    fun format(p: CharSequence, d: Date): CharSequence = java.text.SimpleDateFormat(p.toString(), Locale.getDefault()).format(d); fun format(p: CharSequence, ms: Long) = format(p, Date(ms)); fun format(p: CharSequence, c: Calendar) = format(p, c.time)
}
object DateUtils {
    const val SECOND_IN_MILLIS = 1000L; const val MINUTE_IN_MILLIS = 60000L; const val HOUR_IN_MILLIS = 3600000L; const val DAY_IN_MILLIS = 86400000L; const val WEEK_IN_MILLIS = 604800000L; const val YEAR_IN_MILLIS = 31449600000L
    const val FORMAT_SHOW_TIME = 1; const val FORMAT_SHOW_WEEKDAY = 2; const val FORMAT_SHOW_YEAR = 4; const val FORMAT_NO_YEAR = 8; const val FORMAT_SHOW_DATE = 16; const val FORMAT_NO_MONTH_DAY = 32; const val FORMAT_12HOUR = 64; const val FORMAT_24HOUR = 128; const val FORMAT_ABBREV_TIME = 0x4000; const val FORMAT_ABBREV_WEEKDAY = 0x8000; const val FORMAT_ABBREV_MONTH = 0x10000; const val FORMAT_NUMERIC_DATE = 0x20000; const val FORMAT_ABBREV_RELATIVE = 0x40000; const val FORMAT_ABBREV_ALL = 0x80000
    fun isToday(ms: Long) = NSCalendar.currentCalendar.isDateInToday(ns(ms))
    fun formatElapsedTime(s: Long): String { val h = s / 3600; val m = s / 60 % 60; val x = s % 60; return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${x.toString().padStart(2, '0')}" else "${m.toString().padStart(2, '0')}:${x.toString().padStart(2, '0')}" }
    fun getRelativeTimeSpanString(t: Long): CharSequence = getRelativeTimeSpanString(t, System.currentTimeMillis(), MINUTE_IN_MILLIS)
    fun getRelativeTimeSpanString(t: Long, now: Long, min: Long, f: Int = 0): CharSequence { val d = kotlin.math.abs(now - t); if (d >= WEEK_IN_MILLIS) return formatDateTime(null, t, FORMAT_SHOW_DATE); val r = NSRelativeDateTimeFormatter(); r.dateTimeStyle = NSRelativeDateTimeFormatterStyle.NSRelativeDateTimeFormatterStyleNamed; if (f and FORMAT_ABBREV_RELATIVE != 0) r.unitsStyle = NSRelativeDateTimeFormatterUnitsStyle.NSRelativeDateTimeFormatterUnitsStyleShort; val x = if (d < min) 0L else t - now; r.locale = nsl(null); return r.localizedStringFromTimeInterval(if (x == 0L) 0.0 else x / 1000.0) }
    fun formatDateTime(c: Context?, ms: Long, f: Int): String = formatDateRange(c, ms, ms, f)
    fun formatDateRange(c: Context?, a: Long, b: Long, f: Int): String {
        val t = StringBuilder(); if (f and FORMAT_SHOW_WEEKDAY != 0) t.append(if (f and (FORMAT_ABBREV_WEEKDAY or FORMAT_ABBREV_ALL) != 0) "EEE" else "EEEE")
        val day = f and FORMAT_SHOW_DATE != 0 || (f and (FORMAT_SHOW_TIME or FORMAT_SHOW_WEEKDAY or FORMAT_SHOW_YEAR) == 0)
        if (day) { t.append(if (f and FORMAT_NUMERIC_DATE != 0) "M" else if (f and (FORMAT_ABBREV_MONTH or FORMAT_ABBREV_ALL) != 0) "MMM" else "MMMM"); if (f and FORMAT_NO_MONTH_DAY == 0) t.append("d"); val k = Calendar.getInstance(); val y = k.get(Calendar.YEAR); k.timeInMillis = a; if (f and FORMAT_SHOW_YEAR != 0 || (f and FORMAT_NO_YEAR == 0 && k.get(Calendar.YEAR) != y)) t.append("y") }
        if (f and FORMAT_SHOW_TIME != 0) t.append(if (f and FORMAT_24HOUR != 0 || (f and FORMAT_12HOUR == 0 && DateFormat.is24HourFormat(c))) "Hm" else "hm")
        if (a == b) return NSDateFormatter().also { it.locale = nsl(c); it.setLocalizedDateFormatFromTemplate(t.toString()) }.stringFromDate(ns(a)).replace('\u202f', ' ')
        return NSDateIntervalFormatter().also { it.locale = nsl(c); it.dateTemplate = t.toString() }.stringFromDate(ns(a), ns(b)).replace('\u202f', ' ')
    }
}
