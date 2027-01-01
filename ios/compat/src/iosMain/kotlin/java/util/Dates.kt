@file:Suppress("unused")
package java.util

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import platform.Foundation.*

open class Date(var time: Long = System.currentTimeMillis()) : Comparable<Date> {
    fun before(o: Date) = time < o.time
    fun after(o: Date) = time > o.time
    fun toInstant() = Instant.ofEpochMilli(time)
    override fun compareTo(other: Date) = time.compareTo(other.time)
    override fun equals(other: Any?) = other is Date && other.time == time
    override fun hashCode() = time.hashCode()
    override fun toString() = java.text.SimpleDateFormat("EEE MMM dd HH:mm:ss zzz yyyy", Locale.US).format(this)
    companion object { fun from(i: Instant) = Date(i.toEpochMilli()) }
}
class TimeZone internal constructor(internal val z: ZoneId) {
    val id: String get() = if (z.id == "Z") "GMT" else z.id
    val rawOffset: Int get() = z.ns.let { (it.secondsFromGMT - it.daylightSavingTimeOffset.toLong()).toInt() * 1000 }
    val displayName: String get() = z.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())
    fun getOffset(ms: Long): Int = z.offsetAt(ms.floorDiv(1000L)).totalSeconds * 1000
    fun toZoneId() = z
    fun inDaylightTime(d: Date) = z.ns.isDaylightSavingTimeForDate(NSDate(timeIntervalSinceReferenceDate = d.time / 1000.0 - 978307200.0))
    override fun equals(other: Any?) = other is TimeZone && other.z == z
    override fun hashCode() = z.hashCode()
    companion object {
        fun getDefault() = TimeZone(ZoneId.systemDefault())
        fun getTimeZone(s: String) = TimeZone(try { ZoneId.of(s) } catch (e: java.time.DateTimeException) { ZoneId.of("GMT") })
        fun getTimeZone(z: ZoneId) = TimeZone(z)
        fun getAvailableIDs(): Array<String> = ZoneId.getAvailableZoneIds().toTypedArray()
    }
}
open class Calendar protected constructor(z: TimeZone) : Comparable<Calendar> {
    private var t: ZonedDateTime = Instant.now().atZone(z.z)
    var timeZone: TimeZone = z
        set(v) { field = v; t = t.withZoneSameInstant(v.z) }
    var timeInMillis: Long
        get() = t.toInstant().toEpochMilli()
        set(v) { t = Instant.ofEpochMilli(v).atZone(timeZone.z) }
    var time: Date
        get() = Date(timeInMillis)
        set(v) { timeInMillis = v.time }
    var firstDayOfWeek: Int = NSCalendar.currentCalendar.firstWeekday.toInt()
    fun get(f: Int): Int = when (f) {
        ERA -> 1; YEAR -> t.year; MONTH -> t.monthValue - 1; DAY_OF_MONTH -> t.dayOfMonth; DAY_OF_YEAR -> t.dayOfYear; DAY_OF_WEEK -> t.dayOfWeek.value % 7 + 1
        AM_PM -> if (t.hour < 12) 0 else 1; HOUR -> t.hour % 12; HOUR_OF_DAY -> t.hour; MINUTE -> t.minute; SECOND -> t.second; MILLISECOND -> t.nano / 1_000_000
        WEEK_OF_YEAR -> NSCalendar.currentCalendar.component(NSCalendarUnitWeekOfYear, NSDate(timeIntervalSinceReferenceDate = timeInMillis / 1000.0 - 978307200.0)).toInt()
        ZONE_OFFSET -> timeZone.rawOffset; DST_OFFSET -> timeZone.getOffset(timeInMillis) - timeZone.rawOffset
        else -> throw IllegalArgumentException("field $f")
    }
    fun set(f: Int, v: Int) {
        val l = t.toLocalDateTime()
        t = when (f) {
            YEAR -> l.withYear(v); MONTH -> l.plusMonths((v - (l.monthValue - 1)).toLong()); DAY_OF_MONTH -> l.plusDays((v - l.dayOfMonth).toLong()); DAY_OF_YEAR -> l.plusDays((v - l.dayOfYear).toLong()); DAY_OF_WEEK -> l.plusDays(((v - firstDayOfWeek + 7) % 7 - (get(DAY_OF_WEEK) - firstDayOfWeek + 7) % 7).toLong())
            HOUR_OF_DAY -> l.plusHours((v - l.hour).toLong()); HOUR -> l.plusHours((v - l.hour % 12).toLong()); MINUTE -> l.plusMinutes((v - l.minute).toLong()); SECOND -> l.plusSeconds((v - l.second).toLong()); MILLISECOND -> l.withNano(v * 1_000_000); AM_PM -> l.plusHours((v - get(AM_PM)) * 12L)
            else -> throw IllegalArgumentException("field $f")
        }.atZone(timeZone.z)
    }
    operator fun set(f: Int, v: Int, unused: Unit) = set(f, v)
    fun set(y: Int, m: Int, d: Int) { val l = t.toLocalDateTime(); t = LocalDateTime.of(java.time.LocalDate.of(y, 1, 1).plusMonths(m.toLong()).plusDays(d - 1L), l.toLocalTime()).atZone(timeZone.z) }
    fun set(y: Int, m: Int, d: Int, h: Int, mi: Int, s: Int = 0) { set(y, m, d); set(HOUR_OF_DAY, h); set(MINUTE, mi); set(SECOND, s) }
    fun add(f: Int, n: Int) { val k = n.toLong(); t = when (f) { YEAR -> t.plusYears(k); MONTH -> t.plusMonths(k); WEEK_OF_YEAR -> t.plusWeeks(k); DAY_OF_MONTH, DAY_OF_YEAR, DAY_OF_WEEK -> t.plusDays(k); HOUR, HOUR_OF_DAY -> t.plusHours(k); MINUTE -> t.plusMinutes(k); SECOND -> t.plusSeconds(k); MILLISECOND -> t.toInstant().plusMillis(k).atZone(timeZone.z); else -> throw IllegalArgumentException("field $f") } }
    fun clear() { timeInMillis = -timeZone.getOffset(0).toLong() }
    fun getActualMaximum(f: Int) = when (f) { DAY_OF_MONTH -> t.toLocalDate().lengthOfMonth(); DAY_OF_YEAR -> t.toLocalDate().lengthOfYear(); else -> throw IllegalArgumentException("field $f") }
    fun before(o: Any?) = o is Calendar && this < o
    fun after(o: Any?) = o is Calendar && this > o
    fun clone(): Any = Calendar(timeZone).also { it.timeInMillis = timeInMillis }
    override fun compareTo(other: Calendar) = timeInMillis.compareTo(other.timeInMillis)
    companion object {
        const val ERA = 0; const val YEAR = 1; const val MONTH = 2; const val WEEK_OF_YEAR = 3; const val DATE = 5; const val DAY_OF_MONTH = 5; const val DAY_OF_YEAR = 6; const val DAY_OF_WEEK = 7
        const val AM_PM = 9; const val HOUR = 10; const val HOUR_OF_DAY = 11; const val MINUTE = 12; const val SECOND = 13; const val MILLISECOND = 14; const val ZONE_OFFSET = 15; const val DST_OFFSET = 16
        const val SUNDAY = 1; const val MONDAY = 2; const val TUESDAY = 3; const val WEDNESDAY = 4; const val THURSDAY = 5; const val FRIDAY = 6; const val SATURDAY = 7
        const val JANUARY = 0; const val FEBRUARY = 1; const val MARCH = 2; const val APRIL = 3; const val MAY = 4; const val JUNE = 5; const val JULY = 6; const val AUGUST = 7; const val SEPTEMBER = 8; const val OCTOBER = 9; const val NOVEMBER = 10; const val DECEMBER = 11
        fun getInstance() = Calendar(TimeZone.getDefault())
        fun getInstance(z: TimeZone) = Calendar(z)
        fun getInstance(l: Locale) = Calendar(TimeZone.getDefault())
        fun getInstance(z: TimeZone, l: Locale) = Calendar(z)
    }
}
class GregorianCalendar(z: TimeZone = TimeZone.getDefault()) : Calendar(z)
class Currency private constructor(val currencyCode: String) {
    val symbol: String get() = getSymbol(Locale.getDefault())
    fun getSymbol(l: Locale): String = NSNumberFormatter().let { it.locale = l.ns; it.numberStyle = NSNumberFormatterCurrencyStyle; it.currencyCode = currencyCode; it.currencySymbol ?: currencyCode }
    override fun toString() = currencyCode
    companion object { fun getInstance(c: String) = Currency(c); fun getInstance(l: Locale) = Currency((l.ns.objectForKey(NSLocaleCurrencyCode) as? String) ?: "USD") }
}
