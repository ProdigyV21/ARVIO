@file:Suppress("unused")
package java.time
import arvio.compat.text.Regex
import arvio.compat.text.replace
import arvio.compat.text.split

import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.Names
import java.time.format.TextStyle
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit
import java.time.temporal.Fields
import java.time.temporal.TemporalAccessor
import java.time.temporal.TemporalAmount
import platform.Foundation.*

open class DateTimeException(message: String? = null, cause: Throwable? = null) : RuntimeException(message, cause)

private fun p2(v: Int) = if (v < 10) "0$v" else v.toString()
private fun yr(y: Int) = when { y in 0..9999 -> y.toString().padStart(4, '0'); y < 0 -> "-" + (-y).toString().padStart(4, '0'); else -> "+$y" }
private fun frac(n: Int): String = when { n == 0 -> ""; n % 1_000_000 == 0 -> "." + (n / 1_000_000).toString().padStart(3, '0'); n % 1000 == 0 -> "." + (n / 1000).toString().padStart(6, '0'); else -> "." + n.toString().padStart(9, '0') }

enum class DayOfWeek : TemporalAccessor {
    MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY;
    val value: Int get() = ordinal + 1
    fun plus(n: Long) = entries[(((ordinal + n) % 7 + 7) % 7).toInt()]
    fun minus(n: Long) = plus(-n)
    fun getDisplayName(s: TextStyle, l: java.util.Locale): String = Names.of(l).day(this, s)
    override fun fill(f: Fields) { f.dow = value }
    companion object { fun of(n: Int) = entries[n - 1]; fun from(t: TemporalAccessor) = LocalDate.from(t).dayOfWeek }
}
enum class Month : TemporalAccessor {
    JANUARY, FEBRUARY, MARCH, APRIL, MAY, JUNE, JULY, AUGUST, SEPTEMBER, OCTOBER, NOVEMBER, DECEMBER;
    val value: Int get() = ordinal + 1
    fun plus(n: Long) = entries[(((ordinal + n) % 12 + 12) % 12).toInt()]
    fun length(leap: Boolean) = when (this) { FEBRUARY -> if (leap) 29 else 28; APRIL, JUNE, SEPTEMBER, NOVEMBER -> 30; else -> 31 }
    fun getDisplayName(s: TextStyle, l: java.util.Locale): String = Names.of(l).month(this, s)
    override fun fill(f: Fields) { f.month = value }
    companion object { fun of(n: Int) = entries.getOrNull(n - 1) ?: throw DateTimeException("Invalid value for MonthOfYear: $n") }
}
class Year private constructor(val value: Int) { fun isLeap() = Year.isLeap(value.toLong()); override fun toString() = value.toString(); companion object { fun now() = Year(LocalDate.now().year); fun now(z: ZoneId) = Year(LocalDate.now(z).year); fun of(y: Int) = Year(y); fun isLeap(y: Long) = y and 3 == 0L && (y % 100 != 0L || y % 400 == 0L) } }

class LocalDate private constructor(val year: Int, val monthValue: Int, val dayOfMonth: Int) : TemporalAccessor, Comparable<LocalDate> {
    val month: Month get() = Month.entries[monthValue - 1]
    val dayOfWeek: DayOfWeek get() = DayOfWeek.entries[(((toEpochDay() + 3) % 7 + 7) % 7).toInt()]
    val dayOfYear: Int get() = (toEpochDay() - of(year, 1, 1).toEpochDay()).toInt() + 1
    val isLeapYear: Boolean get() = Year.isLeap(year.toLong())
    fun isLeapYear() = Year.isLeap(year.toLong())
    fun lengthOfMonth() = month.length(Year.isLeap(year.toLong()))
    fun lengthOfYear() = if (Year.isLeap(year.toLong())) 366 else 365
    fun toEpochDay(): Long {
        val y = if (monthValue <= 2) year - 1L else year.toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (monthValue + (if (monthValue > 2) -3 else 9)) + 2) / 5 + dayOfMonth - 1
        return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
    }
    fun plusDays(n: Long) = if (n == 0L) this else ofEpochDay(toEpochDay() + n)
    fun plusWeeks(n: Long) = plusDays(n * 7)
    fun plusMonths(n: Long): LocalDate { val t = year * 12L + monthValue - 1 + n; val y = t.floorDiv(12L).toInt(); val m = t.mod(12L).toInt() + 1; return of(y, m, minOf(dayOfMonth, Month.entries[m - 1].length(Year.isLeap(y.toLong())))) }
    fun plusYears(n: Long) = plusMonths(n * 12)
    fun minusDays(n: Long) = plusDays(-n)
    fun minusWeeks(n: Long) = plusDays(-n * 7)
    fun minusMonths(n: Long) = plusMonths(-n)
    fun minusYears(n: Long) = plusMonths(-n * 12)
    fun plus(n: Long, u: ChronoUnit): LocalDate = when (u) { ChronoUnit.DAYS -> plusDays(n); ChronoUnit.WEEKS -> plusWeeks(n); ChronoUnit.MONTHS -> plusMonths(n); ChronoUnit.YEARS -> plusYears(n); else -> throw DateTimeException("Unsupported unit: $u") }
    fun minus(n: Long, u: ChronoUnit) = plus(-n, u)
    fun withDayOfMonth(d: Int) = of(year, monthValue, d)
    fun withDayOfYear(d: Int) = of(year, 1, 1).plusDays(d - 1L)
    fun withMonth(m: Int) = of(year, m, minOf(dayOfMonth, Month.of(m).length(isLeapYear)))
    fun withYear(y: Int) = plusYears((y - year).toLong())
    fun with(a: java.time.temporal.TemporalAdjuster): LocalDate = a.adjustInto(this)
    fun isBefore(o: LocalDate) = this < o
    fun isAfter(o: LocalDate) = this > o
    fun isEqual(o: LocalDate) = this == o
    fun atStartOfDay() = LocalDateTime.of(this, LocalTime.MIDNIGHT)
    fun atStartOfDay(z: ZoneId) = atStartOfDay().atZone(z)
    fun atTime(h: Int, m: Int) = LocalDateTime.of(this, LocalTime.of(h, m))
    fun atTime(h: Int, m: Int, s: Int) = LocalDateTime.of(this, LocalTime.of(h, m, s))
    fun atTime(t: LocalTime) = LocalDateTime.of(this, t)
    fun until(o: LocalDate, u: ChronoUnit): Long = u.between(this, o)
    fun until(o: LocalDate): Period { var m = (o.year * 12 + o.monthValue) - (year * 12 + monthValue); if (m > 0 && plusMonths(m.toLong()) > o) m-- else if (m < 0 && plusMonths(m.toLong()) < o) m++; return Period(m / 12, m % 12, (o.toEpochDay() - plusMonths(m.toLong()).toEpochDay()).toInt()) }
    fun datesUntil(o: LocalDate) = (toEpochDay() until o.toEpochDay()).map { ofEpochDay(it) }
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun fill(f: Fields) { f.year = year; f.month = monthValue; f.day = dayOfMonth }
    override fun compareTo(other: LocalDate): Int { val a = year.compareTo(other.year); if (a != 0) return a; val b = monthValue.compareTo(other.monthValue); return if (b != 0) b else dayOfMonth.compareTo(other.dayOfMonth) }
    override fun equals(other: Any?) = other is LocalDate && other.year == year && other.monthValue == monthValue && other.dayOfMonth == dayOfMonth
    override fun hashCode() = (year shl 9) xor (monthValue shl 5) xor dayOfMonth
    override fun toString() = yr(year) + "-" + p2(monthValue) + "-" + p2(dayOfMonth)
    companion object {
        val MIN = LocalDate(-999999999, 1, 1)
        val MAX = LocalDate(999999999, 12, 31)
        val EPOCH = LocalDate(1970, 1, 1)
        fun of(y: Int, m: Int, d: Int): LocalDate {
            if (m !in 1..12) throw DateTimeException("Invalid value for MonthOfYear (valid values 1 - 12): $m")
            if (d !in 1..31) throw DateTimeException("Invalid value for DayOfMonth (valid values 1 - 28/31): $d")
            if (d > 28 && d > Month.entries[m - 1].length(Year.isLeap(y.toLong()))) throw DateTimeException("Invalid date '${Month.entries[m - 1]} $d'")
            return LocalDate(y, m, d)
        }
        fun of(y: Int, m: Month, d: Int) = of(y, m.value, d)
        fun ofYearDay(y: Int, d: Int) = of(y, 1, 1).plusDays(d - 1L)
        fun ofEpochDay(n: Long): LocalDate {
            val z = n + 719468; val era = (if (z >= 0) z else z - 146096) / 146097; val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365; val doy = doe - (365 * yoe + yoe / 4 - yoe / 100); val mp = (5 * doy + 2) / 153
            val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
            return LocalDate((yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt(), m, (doy - (153 * mp + 2) / 5 + 1).toInt())
        }
        fun ofInstant(i: Instant, z: ZoneId) = i.atZone(z).toLocalDate()
        fun now() = now(ZoneId.systemDefault())
        fun now(z: ZoneId) = Instant.now().atZone(z).toLocalDate()
        fun now(c: Clock) = c.instant().atZone(c.zone).toLocalDate()
        fun from(t: TemporalAccessor) = t.fields().date(t)
        fun parse(t: CharSequence?) = Iso(t ?: throw NullPointerException("text")).run { date().also { end() } }
        fun parse(t: CharSequence?, f: DateTimeFormatter) = f.parse(t ?: throw NullPointerException("text"), { from(it) })
    }
}

class LocalTime private constructor(val hour: Int, val minute: Int, val second: Int, val nano: Int) : TemporalAccessor, Comparable<LocalTime> {
    fun toSecondOfDay() = hour * 3600 + minute * 60 + second
    fun toNanoOfDay() = toSecondOfDay() * 1_000_000_000L + nano
    fun plusNanos(n: Long) = ofNanoOfDay((toNanoOfDay() + n % DAY).mod(DAY))
    fun plusSeconds(n: Long) = plusNanos((n % 86400) * 1_000_000_000L)
    fun plusMinutes(n: Long) = plusSeconds((n % 1440) * 60)
    fun plusHours(n: Long) = plusSeconds((n % 24) * 3600)
    fun minusMinutes(n: Long) = plusMinutes(-n)
    fun minusHours(n: Long) = plusHours(-n)
    fun withHour(h: Int) = of(h, minute, second, nano)
    fun withMinute(m: Int) = of(hour, m, second, nano)
    fun withSecond(s: Int) = of(hour, minute, s, nano)
    fun withNano(n: Int) = of(hour, minute, second, n)
    fun truncatedTo(u: ChronoUnit) = ofNanoOfDay(toNanoOfDay() / u.nanos * u.nanos)
    fun isBefore(o: LocalTime) = this < o
    fun isAfter(o: LocalTime) = this > o
    fun atDate(d: LocalDate) = LocalDateTime.of(d, this)
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun fill(f: Fields) { f.hour = hour; f.minute = minute; f.second = second; f.nano = nano }
    override fun compareTo(other: LocalTime) = toNanoOfDay().compareTo(other.toNanoOfDay())
    override fun equals(other: Any?) = other is LocalTime && other.toNanoOfDay() == toNanoOfDay()
    override fun hashCode() = toNanoOfDay().hashCode()
    override fun toString() = p2(hour) + ":" + p2(minute) + if (second == 0 && nano == 0) "" else ":" + p2(second) + frac(nano)
    companion object {
        private const val DAY = 86_400_000_000_000L
        val MIDNIGHT = LocalTime(0, 0, 0, 0)
        val MIN = MIDNIGHT
        val NOON = LocalTime(12, 0, 0, 0)
        val MAX = LocalTime(23, 59, 59, 999_999_999)
        fun of(h: Int, m: Int, s: Int = 0, n: Int = 0): LocalTime {
            if (h !in 0..23) throw DateTimeException("Invalid value for HourOfDay (valid values 0 - 23): $h")
            if (m !in 0..59) throw DateTimeException("Invalid value for MinuteOfHour (valid values 0 - 59): $m")
            if (s !in 0..59) throw DateTimeException("Invalid value for SecondOfMinute (valid values 0 - 59): $s")
            return LocalTime(h, m, s, n)
        }
        fun ofSecondOfDay(n: Long) = ofNanoOfDay(n * 1_000_000_000L)
        fun ofNanoOfDay(n: Long): LocalTime { val s = (n / 1_000_000_000L).toInt(); return LocalTime(s / 3600, s / 60 % 60, s % 60, (n % 1_000_000_000L).toInt()) }
        fun now() = LocalDateTime.now().toLocalTime()
        fun now(z: ZoneId) = LocalDateTime.now(z).toLocalTime()
        fun from(t: TemporalAccessor) = t.fields().time(t)
        fun parse(t: CharSequence?) = Iso(t ?: throw NullPointerException("text")).run { time().also { end() } }
        fun parse(t: CharSequence?, f: DateTimeFormatter) = f.parse(t ?: throw NullPointerException("text"), { from(it) })
    }
}

class LocalDateTime private constructor(private val d: LocalDate, private val t: LocalTime) : TemporalAccessor, Comparable<LocalDateTime> {
    val year get() = d.year; val monthValue get() = d.monthValue; val month get() = d.month; val dayOfMonth get() = d.dayOfMonth; val dayOfWeek get() = d.dayOfWeek; val dayOfYear get() = d.dayOfYear
    val hour get() = t.hour; val minute get() = t.minute; val second get() = t.second; val nano get() = t.nano
    fun toLocalDate() = d
    fun toLocalTime() = t
    fun toEpochSecond(o: ZoneOffset) = d.toEpochDay() * 86400 + t.toSecondOfDay() - o.totalSeconds
    fun toInstant(o: ZoneOffset) = Instant.ofEpochSecond(toEpochSecond(o), nano.toLong())
    fun atZone(z: ZoneId): ZonedDateTime = ZonedDateTime.of(this, z)
    fun atOffset(o: ZoneOffset) = OffsetDateTime.of(this, o)
    fun plusSeconds(n: Long): LocalDateTime { val s = d.toEpochDay() * 86400 + t.toSecondOfDay() + n; return LocalDateTime(LocalDate.ofEpochDay(s.floorDiv(86400L)), LocalTime.ofNanoOfDay(s.mod(86400L) * 1_000_000_000L + nano)) }
    fun plusNanos(n: Long): LocalDateTime { val x = nano + n; return withNano(0).plusSeconds(x.floorDiv(1_000_000_000L)).withNano(x.mod(1_000_000_000L).toInt()) }
    fun plusMinutes(n: Long) = plusSeconds(n * 60)
    fun plusHours(n: Long) = plusSeconds(n * 3600)
    fun plusDays(n: Long) = LocalDateTime(d.plusDays(n), t)
    fun plusWeeks(n: Long) = plusDays(n * 7)
    fun plusMonths(n: Long) = LocalDateTime(d.plusMonths(n), t)
    fun plusYears(n: Long) = LocalDateTime(d.plusYears(n), t)
    fun minusSeconds(n: Long) = plusSeconds(-n)
    fun minusMinutes(n: Long) = plusMinutes(-n)
    fun minusHours(n: Long) = plusHours(-n)
    fun minusDays(n: Long) = plusDays(-n)
    fun minusWeeks(n: Long) = plusWeeks(-n)
    fun minusMonths(n: Long) = plusMonths(-n)
    fun minusYears(n: Long) = plusYears(-n)
    fun plus(a: TemporalAmount): LocalDateTime = when (a) { is Duration -> plusSeconds(a.seconds).plusNanos(a.nano.toLong()); is Period -> LocalDateTime(d.plusMonths(a.toTotalMonths()).plusDays(a.days.toLong()), t); else -> this }
    fun withHour(h: Int) = LocalDateTime(d, t.withHour(h))
    fun withMinute(m: Int) = LocalDateTime(d, t.withMinute(m))
    fun withSecond(s: Int) = LocalDateTime(d, t.withSecond(s))
    fun withNano(n: Int) = LocalDateTime(d, t.withNano(n))
    fun withDayOfMonth(n: Int) = LocalDateTime(d.withDayOfMonth(n), t)
    fun withYear(n: Int) = LocalDateTime(d.withYear(n), t)
    fun truncatedTo(u: ChronoUnit) = if (u == ChronoUnit.DAYS) LocalDateTime(d, LocalTime.MIDNIGHT) else LocalDateTime(d, t.truncatedTo(u))
    fun isBefore(o: LocalDateTime) = this < o
    fun isAfter(o: LocalDateTime) = this > o
    fun isEqual(o: LocalDateTime) = this == o
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun fill(f: Fields) { d.fill(f); t.fill(f) }
    override fun compareTo(other: LocalDateTime): Int { val a = d.compareTo(other.d); return if (a != 0) a else t.compareTo(other.t) }
    override fun equals(other: Any?) = other is LocalDateTime && other.d == d && other.t == t
    override fun hashCode() = d.hashCode() xor t.hashCode()
    override fun toString() = "${d}T$t"
    companion object {
        val MIN = LocalDateTime(LocalDate.MIN, LocalTime.MIN)
        val MAX = LocalDateTime(LocalDate.MAX, LocalTime.MAX)
        fun of(d: LocalDate, t: LocalTime) = LocalDateTime(d, t)
        fun of(y: Int, mo: Int, d: Int, h: Int, m: Int, s: Int = 0, n: Int = 0) = LocalDateTime(LocalDate.of(y, mo, d), LocalTime.of(h, m, s, n))
        fun of(y: Int, mo: Month, d: Int, h: Int, m: Int, s: Int = 0, n: Int = 0) = LocalDateTime(LocalDate.of(y, mo, d), LocalTime.of(h, m, s, n))
        fun ofEpochSecond(s: Long, n: Int, o: ZoneOffset): LocalDateTime { val x = s + o.totalSeconds; return LocalDateTime(LocalDate.ofEpochDay(x.floorDiv(86400L)), LocalTime.ofNanoOfDay(x.mod(86400L) * 1_000_000_000L + n)) }
        fun ofInstant(i: Instant, z: ZoneId) = ofEpochSecond(i.epochSecond, i.nano, z.offsetAt(i.epochSecond))
        fun now() = now(ZoneId.systemDefault())
        fun now(z: ZoneId) = ofInstant(Instant.now(), z)
        fun now(c: Clock) = ofInstant(c.instant(), c.zone)
        fun from(t: TemporalAccessor) = t.fields().let { LocalDateTime(it.date(t), it.time(t)) }
        fun parse(t: CharSequence?) = Iso(t ?: throw NullPointerException("text")).run { dateTime().also { end() } }
        fun parse(t: CharSequence?, f: DateTimeFormatter) = f.parse(t ?: throw NullPointerException("text"), { from(it) })
    }
}

open class ZoneId internal constructor(val id: String, private val tz: NSTimeZone?) {
    internal open fun offsetAt(sec: Long): ZoneOffset = ZoneOffset.ofTotalSeconds(tz!!.secondsFromGMTForDate(NSDate(timeIntervalSinceReferenceDate = sec - 978307200.0)).toInt())
    /** The offset Android picks for a local time: the earlier one when a time comes twice, the one from before when it does not exist. */
    internal fun offsetFor(local: Long): ZoneOffset { val a = offsetAt(local - 86400); if (offsetAt(local - a.totalSeconds) == a) return a; val b = offsetAt(local + 86400); return if (offsetAt(local - b.totalSeconds) == b) b else a }
    internal val ns: NSTimeZone get() = tz ?: NSTimeZone.timeZoneForSecondsFromGMT((this as ZoneOffset).totalSeconds.toLong())
    open fun normalized(): ZoneId = this
    val rules: java.time.zone.ZoneRules get() = java.time.zone.ZoneRules(this)
    fun getDisplayName(s: TextStyle, l: java.util.Locale): String = tz?.localizedName(if (s == TextStyle.FULL) NSTimeZoneNameStyle.NSTimeZoneNameStyleGeneric else NSTimeZoneNameStyle.NSTimeZoneNameStyleShortGeneric, l.ns) ?: id
    override fun toString() = id
    override fun equals(other: Any?) = other is ZoneId && other.id == id
    override fun hashCode() = id.hashCode()
    companion object {
        fun systemDefault(): ZoneId = NSTimeZone.localTimeZone.name.let { if (it == "GMT") of("GMT") else ZoneId(it, NSTimeZone.timeZoneWithName(it) ?: NSTimeZone.localTimeZone) }
        fun of(s: String): ZoneId {
            if (s == "Z" || (s.length > 1 && (s[0] == '+' || s[0] == '-'))) return ZoneOffset.of(s)
            for (p in listOf("UTC", "GMT", "UT")) if (s.startsWith(p) && s.length > p.length && s[p.length] in "+-") { val o = ZoneOffset.of(s.substring(p.length)); return ZoneId(s, NSTimeZone.timeZoneForSecondsFromGMT(o.totalSeconds.toLong())) }
            if (s == "UTC" || s == "GMT" || s == "UT") return ZoneId(s, NSTimeZone.timeZoneForSecondsFromGMT(0))
            if (!s.all { it.isLetterOrDigit() || it in "/_+-~." } || s.length < 2) throw DateTimeException("Invalid ID for region-based ZoneId, invalid format: $s")
            val z = (if ('/' in s || s in setOf("CET", "MET", "EET", "WET", "Japan", "Turkey", "Israel", "Iran", "Egypt", "Cuba", "Eire", "Portugal", "Poland", "Singapore", "Hongkong", "Iceland", "Jamaica", "Libya", "Navajo", "NZ", "PRC", "ROC", "ROK", "Zulu", "Universal", "GB")) NSTimeZone.timeZoneWithName(s) else null) ?: throw java.time.zone.ZoneRulesException("Unknown time-zone ID: $s")
            return ZoneId(s, z)
        }
        fun getAvailableZoneIds(): Set<String> = NSTimeZone.knownTimeZoneNames.map { it.toString() }.toSet()
        fun from(t: TemporalAccessor): ZoneId = t.fields().let { it.zone ?: it.offset } ?: throw DateTimeException("Unable to obtain ZoneId from $t")
    }
}
class ZoneOffset private constructor(val totalSeconds: Int) : ZoneId(name(totalSeconds), null), Comparable<ZoneOffset> {
    override fun offsetAt(sec: Long) = this
    override fun compareTo(other: ZoneOffset) = other.totalSeconds - totalSeconds
    companion object {
        private fun name(t: Int): String { if (t == 0) return "Z"; val a = kotlin.math.abs(t); return (if (t < 0) "-" else "+") + p2(a / 3600) + ":" + p2(a / 60 % 60) + if (a % 60 != 0) ":" + p2(a % 60) else "" }
        val UTC = ZoneOffset(0)
        private val quarter = HashMap<Int, ZoneOffset>().also { m -> for (q in -72..72) m[q * 900] = if (q == 0) UTC else ZoneOffset(q * 900) }
        fun ofTotalSeconds(n: Int): ZoneOffset { if (n !in -64800..64800) throw DateTimeException("Zone offset not in valid range: -18:00 to +18:00"); return quarter[n] ?: ZoneOffset(n) }
        fun ofHours(h: Int) = ofTotalSeconds(h * 3600)
        fun ofHoursMinutes(h: Int, m: Int) = ofTotalSeconds(h * 3600 + m * 60)
        fun of(s: String): ZoneOffset {
            if (s == "Z") return UTC
            val d = s.drop(1).replace(":", "")
            if (s[0] !in "+-" || d.length !in listOf(1, 2, 4, 6) || !d.all { it in '0'..'9' }) throw DateTimeException("Invalid ID for ZoneOffset, invalid format: $s")
            val x = if (d.length == 1) "0$d" else d
            val t = x.substring(0, 2).toInt() * 3600 + (if (x.length > 2) x.substring(2, 4).toInt() * 60 else 0) + (if (x.length > 4) x.substring(4, 6).toInt() else 0)
            return ofTotalSeconds(if (s[0] == '-') -t else t)
        }
        fun from(t: TemporalAccessor): ZoneOffset = t.fields().offset ?: throw DateTimeException("Unable to obtain ZoneOffset from $t")
    }
}

class ZonedDateTime private constructor(private val l: LocalDateTime, val offset: ZoneOffset, val zone: ZoneId) : TemporalAccessor, Comparable<ZonedDateTime> {
    val year get() = l.year; val monthValue get() = l.monthValue; val month get() = l.month; val dayOfMonth get() = l.dayOfMonth; val dayOfWeek get() = l.dayOfWeek; val dayOfYear get() = l.dayOfYear
    val hour get() = l.hour; val minute get() = l.minute; val second get() = l.second; val nano get() = l.nano
    fun toLocalDate() = l.toLocalDate()
    fun toLocalTime() = l.toLocalTime()
    fun toLocalDateTime() = l
    fun toOffsetDateTime() = OffsetDateTime.of(l, offset)
    fun toEpochSecond() = l.toEpochSecond(offset)
    fun toInstant() = l.toInstant(offset)
    fun withZoneSameInstant(z: ZoneId) = toInstant().atZone(z)
    fun withZoneSameLocal(z: ZoneId) = of(l, z)
    private fun loc(x: LocalDateTime) = of(x, zone)
    private fun ins(s: Long) = ofInstant(toInstant().plusSeconds(s), zone)
    fun plusDays(n: Long) = loc(l.plusDays(n)); fun plusWeeks(n: Long) = loc(l.plusWeeks(n)); fun plusMonths(n: Long) = loc(l.plusMonths(n)); fun plusYears(n: Long) = loc(l.plusYears(n))
    fun plusHours(n: Long) = ins(n * 3600); fun plusMinutes(n: Long) = ins(n * 60); fun plusSeconds(n: Long) = ins(n)
    fun minusDays(n: Long) = plusDays(-n); fun minusWeeks(n: Long) = plusWeeks(-n); fun minusMonths(n: Long) = plusMonths(-n); fun minusYears(n: Long) = plusYears(-n)
    fun minusHours(n: Long) = plusHours(-n); fun minusMinutes(n: Long) = plusMinutes(-n); fun minusSeconds(n: Long) = plusSeconds(-n)
    fun withHour(h: Int) = loc(l.withHour(h)); fun withMinute(m: Int) = loc(l.withMinute(m)); fun withSecond(s: Int) = loc(l.withSecond(s)); fun withNano(n: Int) = loc(l.withNano(n)); fun withDayOfMonth(n: Int) = loc(l.withDayOfMonth(n))
    fun truncatedTo(u: ChronoUnit) = loc(l.truncatedTo(u))
    fun isBefore(o: ZonedDateTime) = toInstant() < o.toInstant()
    fun isAfter(o: ZonedDateTime) = toInstant() > o.toInstant()
    fun isEqual(o: ZonedDateTime) = toInstant() == o.toInstant()
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun fill(f: Fields) { l.fill(f); f.offset = offset; f.zone = zone }
    override fun compareTo(other: ZonedDateTime) = toInstant().compareTo(other.toInstant())
    override fun equals(other: Any?) = other is ZonedDateTime && other.l == l && other.offset == offset && other.zone == zone
    override fun hashCode() = l.hashCode() xor offset.hashCode()
    override fun toString() = "$l$offset" + if (zone == offset) "" else "[$zone]"
    companion object {
        fun of(l: LocalDateTime, z: ZoneId): ZonedDateTime { val s = l.toEpochSecond(ZoneOffset.UTC); val o = z.offsetFor(s); val at = z.offsetAt(s - o.totalSeconds); return if (at == o) ZonedDateTime(l, o, z) else ofInstant(l.toInstant(o), z) }
        fun of(d: LocalDate, t: LocalTime, z: ZoneId) = of(LocalDateTime.of(d, t), z)
        fun of(y: Int, mo: Int, d: Int, h: Int, m: Int, s: Int, n: Int, z: ZoneId) = of(LocalDateTime.of(y, mo, d, h, m, s, n), z)
        fun ofInstant(i: Instant, z: ZoneId): ZonedDateTime { val o = z.offsetAt(i.epochSecond); return ZonedDateTime(LocalDateTime.ofEpochSecond(i.epochSecond, i.nano, o), o, z) }
        fun now() = now(ZoneId.systemDefault())
        fun now(z: ZoneId) = ofInstant(Instant.now(), z)
        fun now(c: Clock) = ofInstant(c.instant(), c.zone)
        fun from(t: TemporalAccessor): ZonedDateTime { if (t is ZonedDateTime) return t; val f = t.fields(); val z = f.zone ?: f.offset ?: throw DateTimeException("Unable to obtain ZonedDateTime from $t"); val l = LocalDateTime.of(f.date(t), f.time(t)); return f.offset?.let { ofInstant(l.toInstant(it), z) } ?: of(l, z) }
        fun parse(t: CharSequence?): ZonedDateTime = Iso(t ?: throw NullPointerException("text")).run { val l = dateTime(); val o = if (i < s.length && s[i] != '[') offset() else null; val z = if (i < s.length && s[i] == '[') ZoneId.of(s.substring(i + 1, s.length - 1)).also { i = s.length } else null; end(); if (o == null && z == null) fail(); if (o != null) ofInstant(l.toInstant(o), z ?: o) else of(l, z!!) }
        fun parse(t: CharSequence?, f: DateTimeFormatter) = f.parse(t ?: throw NullPointerException("text"), { from(it) })
    }
}
class OffsetDateTime private constructor(private val l: LocalDateTime, val offset: ZoneOffset) : TemporalAccessor, Comparable<OffsetDateTime> {
    val year get() = l.year; val monthValue get() = l.monthValue; val month get() = l.month; val dayOfMonth get() = l.dayOfMonth; val dayOfWeek get() = l.dayOfWeek; val dayOfYear get() = l.dayOfYear
    val hour get() = l.hour; val minute get() = l.minute; val second get() = l.second; val nano get() = l.nano
    fun toLocalDate() = l.toLocalDate()
    fun toLocalTime() = l.toLocalTime()
    fun toLocalDateTime() = l
    fun toInstant() = l.toInstant(offset)
    fun toEpochSecond() = l.toEpochSecond(offset)
    fun toZonedDateTime() = ZonedDateTime.ofInstant(toInstant(), offset)
    fun atZoneSameInstant(z: ZoneId) = toInstant().atZone(z)
    fun withOffsetSameInstant(o: ZoneOffset) = toInstant().atOffset(o)
    fun plusDays(n: Long) = OffsetDateTime(l.plusDays(n), offset); fun plusHours(n: Long) = OffsetDateTime(l.plusHours(n), offset); fun plusMinutes(n: Long) = OffsetDateTime(l.plusMinutes(n), offset); fun plusSeconds(n: Long) = OffsetDateTime(l.plusSeconds(n), offset)
    fun minusDays(n: Long) = plusDays(-n); fun minusHours(n: Long) = plusHours(-n); fun minusMinutes(n: Long) = plusMinutes(-n); fun minusSeconds(n: Long) = plusSeconds(-n); fun plusMonths(n: Long) = OffsetDateTime(l.plusMonths(n), offset); fun minusMonths(n: Long) = plusMonths(-n)
    fun isBefore(o: OffsetDateTime) = toInstant() < o.toInstant()
    fun isAfter(o: OffsetDateTime) = toInstant() > o.toInstant()
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun fill(f: Fields) { l.fill(f); f.offset = offset }
    override fun compareTo(other: OffsetDateTime) = toInstant().compareTo(other.toInstant())
    override fun equals(other: Any?) = other is OffsetDateTime && other.l == l && other.offset == offset
    override fun hashCode() = l.hashCode() xor offset.hashCode()
    override fun toString() = "$l$offset"
    companion object {
        fun of(l: LocalDateTime, o: ZoneOffset) = OffsetDateTime(l, o)
        fun of(y: Int, mo: Int, d: Int, h: Int, m: Int, s: Int, n: Int, o: ZoneOffset) = OffsetDateTime(LocalDateTime.of(y, mo, d, h, m, s, n), o)
        fun ofInstant(i: Instant, z: ZoneId) = i.atZone(z).toOffsetDateTime()
        fun now() = ofInstant(Instant.now(), ZoneId.systemDefault())
        fun now(z: ZoneId) = ofInstant(Instant.now(), z)
        fun from(t: TemporalAccessor) = ZonedDateTime.from(t).toOffsetDateTime()
        fun parse(t: CharSequence?) = Iso(t ?: throw NullPointerException("text")).run { val l = dateTime(); val o = offset(); end(); OffsetDateTime(l, o) }
        fun parse(t: CharSequence?, f: DateTimeFormatter) = f.parse(t ?: throw NullPointerException("text"), { from(it) })
    }
}

class Instant private constructor(val epochSecond: Long, val nano: Int) : TemporalAccessor, Comparable<Instant> {
    fun toEpochMilli(): Long = epochSecond * 1000 + nano / 1_000_000
    fun atZone(z: ZoneId) = ZonedDateTime.ofInstant(this, z)
    fun atOffset(o: ZoneOffset) = OffsetDateTime.of(LocalDateTime.ofEpochSecond(epochSecond, nano, o), o)
    fun plusSeconds(n: Long) = ofEpochSecond(epochSecond + n, nano.toLong())
    fun plusMillis(n: Long) = ofEpochSecond(epochSecond + n.floorDiv(1000L), nano + n.mod(1000L) * 1_000_000L)
    fun plusNanos(n: Long) = ofEpochSecond(epochSecond, nano + n)
    fun minusSeconds(n: Long) = plusSeconds(-n)
    fun minusMillis(n: Long) = plusMillis(-n)
    fun plus(n: Long, u: ChronoUnit) = plusSeconds(u.seconds * n).plusNanos(if (u.seconds == 0L) u.nanos * n else 0)
    fun minus(n: Long, u: ChronoUnit) = plus(-n, u)
    operator fun plus(d: Duration) = plusSeconds(d.seconds).plusNanos(d.nano.toLong())
    operator fun minus(d: Duration) = plus(d.negated())
    fun plus(d: TemporalAmount) = plus(d as Duration)
    fun minus(d: TemporalAmount) = minus(d as Duration)
    fun until(o: Instant, u: ChronoUnit) = u.between(this, o)
    fun truncatedTo(u: ChronoUnit): Instant = if (u.seconds > 0) ofEpochSecond(epochSecond.floorDiv(u.seconds) * u.seconds) else Instant(epochSecond, (nano / u.nanos * u.nanos).toInt())
    fun isBefore(o: Instant) = this < o
    fun isAfter(o: Instant) = this > o
    override fun fill(f: Fields) { f.instant = this }
    override fun compareTo(other: Instant): Int { val a = epochSecond.compareTo(other.epochSecond); return if (a != 0) a else nano.compareTo(other.nano) }
    override fun equals(other: Any?) = other is Instant && other.epochSecond == epochSecond && other.nano == nano
    override fun hashCode() = epochSecond.hashCode() + 51 * nano
    override fun toString(): String { val l = LocalDateTime.ofEpochSecond(epochSecond, nano, ZoneOffset.UTC); return "${l.toLocalDate()}T${p2(l.hour)}:${p2(l.minute)}:${p2(l.second)}${frac(nano)}Z" }
    companion object {
        val EPOCH = Instant(0, 0)
        val MIN = Instant(-31557014167219200L, 0)
        val MAX = Instant(31556889864403199L, 999_999_999)
        fun now(): Instant = kotlin.time.Clock.System.now().let { Instant(it.epochSeconds, it.nanosecondsOfSecond) }
        fun now(c: Clock) = c.instant()
        fun ofEpochMilli(n: Long) = Instant(n.floorDiv(1000L), (n.mod(1000L) * 1_000_000).toInt())
        fun ofEpochSecond(n: Long) = Instant(n, 0)
        fun ofEpochSecond(n: Long, a: Long) = Instant(n + a.floorDiv(1_000_000_000L), a.mod(1_000_000_000L).toInt())
        fun from(t: TemporalAccessor): Instant = if (t is Instant) t else t.fields().instant ?: ZonedDateTime.from(t).toInstant()
        fun parse(t: CharSequence?): Instant = Iso(t ?: throw NullPointerException("text")).run { val l = dateTime(); val o = offset(); end(); l.toInstant(o) }
    }
}

class Duration private constructor(val seconds: Long, val nano: Int) : TemporalAmount, Comparable<Duration> {
    fun toMillis() = seconds * 1000 + nano / 1_000_000
    fun toNanos() = seconds * 1_000_000_000L + nano
    fun toSeconds() = seconds
    fun toMinutes() = seconds.floorDiv(60L).let { if (seconds < 0 && seconds % 60 != 0L) seconds / 60 else it }
    fun toHours() = seconds / 3600
    fun toDays() = seconds / 86400
    fun toMinutesPart() = (seconds / 60 % 60).toInt()
    fun toHoursPart() = (seconds / 3600 % 24).toInt()
    fun toSecondsPart() = (seconds % 60).toInt()
    val isZero get() = seconds == 0L && nano == 0
    val isNegative get() = seconds < 0
    fun negated() = ofNanosec(-seconds, -nano.toLong())
    fun abs() = if (isNegative) negated() else this
    operator fun plus(d: Duration) = ofNanosec(seconds + d.seconds, nano + d.nano.toLong())
    operator fun minus(d: Duration) = plus(d.negated())
    fun plusSeconds(n: Long) = Duration(seconds + n, nano); fun plusMinutes(n: Long) = plusSeconds(n * 60); fun plusHours(n: Long) = plusSeconds(n * 3600)
    fun multipliedBy(n: Long) = ofNanosec(seconds * n, nano * n)
    override fun compareTo(other: Duration): Int { val a = seconds.compareTo(other.seconds); return if (a != 0) a else nano.compareTo(other.nano) }
    override fun equals(other: Any?) = other is Duration && other.seconds == seconds && other.nano == nano
    override fun hashCode() = seconds.hashCode() + 51 * nano
    override fun toString(): String { if (isZero) return "PT0S"; val h = seconds / 3600; val m = seconds / 60 % 60; val s = seconds % 60; return "PT" + (if (h != 0L) "${h}H" else "") + (if (m != 0L) "${m}M" else "") + (if (s != 0L || nano != 0) s.toString() + (if (nano > 0) "." + nano.toString().padStart(9, '0').trimEnd('0') else "") + "S" else "") }
    companion object {
        private fun ofNanosec(s: Long, n: Long) = Duration(s + n.floorDiv(1_000_000_000L), n.mod(1_000_000_000L).toInt())
        val ZERO = Duration(0, 0)
        fun ofMillis(n: Long) = ofNanosec(n.floorDiv(1000L), n.mod(1000L) * 1_000_000L)
        fun ofNanos(n: Long) = ofNanosec(0, n)
        fun ofSeconds(n: Long) = Duration(n, 0)
        fun ofMinutes(n: Long) = Duration(n * 60, 0)
        fun ofHours(n: Long) = Duration(n * 3600, 0)
        fun ofDays(n: Long) = Duration(n * 86400, 0)
        fun between(a: TemporalAccessor, b: TemporalAccessor): Duration { val n = ChronoUnit.split(a); val m = ChronoUnit.split(b); return ofNanosec(m.first - n.first, (m.second - n.second).toLong()) }
        private val RX = Regex("([-+]?)P(?:([-+]?[0-9]+)D)?(T(?:([-+]?[0-9]+)H)?(?:([-+]?[0-9]+)M)?(?:([-+]?[0-9]+)(?:[.,]([0-9]{0,9}))?S)?)?", RegexOption.IGNORE_CASE)
        fun parse(t: CharSequence?): Duration { val s = t ?: throw NullPointerException("text")
            val m = RX.matchEntire(s) ?: throw DateTimeParseException("Text cannot be parsed to a Duration", s, 0)
            fun g(i: Int) = m.groups[i]?.value?.removePrefix("+")?.toLongOrNull()
            if (m.groups[3]?.value.equals("T", true) || (g(2) == null && g(4) == null && g(5) == null && g(6) == null)) throw DateTimeParseException("Text cannot be parsed to a Duration", s, 0)
            val f = m.groups[7]?.value?.padEnd(9, '0')?.toLong() ?: 0
            val d = ofNanosec((g(2) ?: 0) * 86400 + (g(4) ?: 0) * 3600 + (g(5) ?: 0) * 60 + (g(6) ?: 0), if (m.groups[6]?.value?.startsWith("-") == true) -f else f)
            return if (m.groups[1]?.value == "-") d.negated() else d
        }
    }
}
class Period(val years: Int, val months: Int, val days: Int) : TemporalAmount {
    fun toTotalMonths() = years * 12L + months
    override fun toString() = "P${years}Y${months}M${days}D"
    companion object { fun between(a: LocalDate, b: LocalDate) = a.until(b); fun ofDays(n: Int) = Period(0, 0, n); fun ofMonths(n: Int) = Period(0, n, 0); fun ofYears(n: Int) = Period(n, 0, 0) }
}
class YearMonth private constructor(val year: Int, val monthValue: Int) : TemporalAccessor, Comparable<YearMonth> {
    val month: Month get() = Month.entries[monthValue - 1]
    fun lengthOfMonth() = month.length(Year.isLeap(year.toLong()))
    fun atDay(d: Int) = LocalDate.of(year, monthValue, d)
    fun atEndOfMonth() = atDay(lengthOfMonth())
    fun plusMonths(n: Long): YearMonth { val t = year * 12L + monthValue - 1 + n; return YearMonth(t.floorDiv(12L).toInt(), t.mod(12L).toInt() + 1) }
    fun minusMonths(n: Long) = plusMonths(-n)
    fun plusYears(n: Long) = plusMonths(n * 12)
    fun isBefore(o: YearMonth) = this < o
    fun isAfter(o: YearMonth) = this > o
    fun format(f: DateTimeFormatter) = f.format(this)
    override fun fill(f: Fields) { f.year = year; f.month = monthValue }
    override fun compareTo(other: YearMonth) = (year * 12L + monthValue).compareTo(other.year * 12L + other.monthValue)
    override fun equals(other: Any?) = other is YearMonth && other.year == year && other.monthValue == monthValue
    override fun hashCode() = year xor (monthValue shl 27)
    override fun toString() = yr(year) + "-" + p2(monthValue)
    companion object {
        fun of(y: Int, m: Int) = YearMonth(y, Month.of(m).value)
        fun of(y: Int, m: Month) = YearMonth(y, m.value)
        fun now() = from(LocalDate.now())
        fun now(z: ZoneId) = from(LocalDate.now(z))
        fun now(c: Clock) = from(LocalDate.now(c))
        fun from(t: TemporalAccessor): YearMonth = t.fields().let { YearMonth(it.year ?: throw DateTimeException("Unable to obtain YearMonth"), it.month ?: throw DateTimeException("Unable to obtain YearMonth")) }
        fun parse(t: CharSequence?) = Iso(t ?: throw NullPointerException("text")).run { val y = num(4, 4); need('-'); val m = num(2, 2); end(); of(y, m) }
        fun parse(t: CharSequence?, f: DateTimeFormatter) = f.parse(t ?: throw NullPointerException("text"), { from(it) })
    }
}
abstract class Clock {
    abstract val zone: ZoneId
    abstract fun instant(): Instant
    open fun withZone(z: ZoneId): Clock = this
    open fun millis() = instant().toEpochMilli()
    private class Sys(override val zone: ZoneId) : Clock() { override fun instant() = Instant.now(); override fun withZone(z: ZoneId) = Sys(z) }
    private class Fixed(val i: Instant, override val zone: ZoneId) : Clock() { override fun instant() = i; override fun withZone(z: ZoneId) = Fixed(i, z) }
    companion object { fun systemUTC(): Clock = Sys(ZoneOffset.UTC); fun systemDefaultZone(): Clock = Sys(ZoneId.systemDefault()); fun system(z: ZoneId): Clock = Sys(z); fun fixed(i: Instant, z: ZoneId): Clock = Fixed(i, z) }
}

/** Reads the ISO forms by hand: programme guides hold hundreds of thousands of them. */
internal class Iso(val s: CharSequence) {
    var i = 0
    fun fail(): Nothing = throw DateTimeParseException("Text '$s' could not be parsed at index $i", s, i)
    fun end() { if (i != s.length) fail() }
    fun need(c: Char) { if (i >= s.length || !s[i].equals(c, true)) fail(); i++ }
    fun num(min: Int, max: Int): Int { var v = 0; var n = 0; while (n < max && i < s.length && s[i] in '0'..'9') { v = v * 10 + (s[i] - '0'); i++; n++ }; if (n < min) fail(); return v }
    private inline fun <T> ok(f: () -> T): T = try { f() } catch (e: DateTimeParseException) { throw e } catch (e: DateTimeException) { throw DateTimeParseException("Text '$s' could not be parsed: ${e.message}", s, 0, e) }
    fun date(): LocalDate { val neg = i < s.length && s[i] == '-'; if (i < s.length && s[i] in "+-") i++; val y = num(4, 9); need('-'); val m = num(2, 2); need('-'); val d = num(2, 2); return ok { LocalDate.of(if (neg) -y else y, m, d) } }
    fun time(): LocalTime {
        val h = num(2, 2); need(':'); val m = num(2, 2); var sec = 0; var n = 0
        if (i < s.length && s[i] == ':') { i++; sec = num(2, 2); if (i < s.length && s[i] == '.') { i++; val a = i; n = num(0, 9); repeat(9 - (i - a)) { n *= 10 } } }
        return ok { LocalTime.of(h, m, sec, n) }
    }
    fun dateTime(): LocalDateTime { val d = date(); need('T'); return LocalDateTime.of(d, time()) }
    fun offset(): ZoneOffset {
        if (i >= s.length) fail()
        if (s[i] == 'Z' || s[i] == 'z') { i++; return ZoneOffset.UTC }
        if (s[i] != '+' && s[i] != '-') fail()
        val neg = s[i++] == '-'; val h = num(2, 2); var m = 0; var sec = 0
        if (i < s.length && s[i] == ':') { i++; m = num(2, 2); if (i < s.length && s[i] == ':') { i++; sec = num(2, 2) } }
        val t = h * 3600 + m * 60 + sec
        return ok { ZoneOffset.ofTotalSeconds(if (neg) -t else t) }
    }
}
