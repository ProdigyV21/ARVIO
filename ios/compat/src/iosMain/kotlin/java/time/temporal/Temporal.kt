@file:Suppress("unused")
package java.time.temporal

import java.time.*

interface TemporalAmount
fun interface TemporalAdjuster { fun adjustInto(d: LocalDate): LocalDate }
typealias Temporal = TemporalAccessor
interface TemporalAccessor {
    fun fill(f: Fields)
    fun fields(): Fields = Fields().also { fill(it) }
    fun isSupported(c: ChronoField) = fields().get(c) != null
    fun get(c: ChronoField): Int = getLong(c).toInt()
    fun getLong(c: ChronoField): Long = fields().get(c) ?: throw DateTimeException("Unsupported field: $c")
}
enum class ChronoField { YEAR, MONTH_OF_YEAR, DAY_OF_MONTH, DAY_OF_WEEK, DAY_OF_YEAR, HOUR_OF_DAY, MINUTE_OF_HOUR, MINUTE_OF_DAY, SECOND_OF_MINUTE, SECOND_OF_DAY, NANO_OF_SECOND, MILLI_OF_SECOND, EPOCH_DAY, INSTANT_SECONDS, OFFSET_SECONDS }
/** What a date or time holds, or what was read from a text. */
class Fields {
    var year: Int? = null; var month: Int? = null; var day: Int? = null; var doy: Int? = null; var dow: Int? = null
    var hour: Int? = null; var hour12: Int? = null; var pm: Boolean? = null; var minute: Int? = null; var second: Int? = null; var nano: Int? = null
    var offset: ZoneOffset? = null; var zone: ZoneId? = null; var instant: Instant? = null
    fun hours(): Int? = hour ?: hour12?.let { it % 12 + if (pm == true) 12 else 0 }
    fun date(t: Any): LocalDate { val y = year; if (y != null) { if (month != null && day != null) return LocalDate.of(y, month!!, day!!); doy?.let { return LocalDate.ofYearDay(y, it) } }; throw DateTimeException("Unable to obtain LocalDate from TemporalAccessor: $t") }
    fun time(t: Any): LocalTime = hours()?.let { LocalTime.of(it, minute ?: 0, second ?: 0, nano ?: 0) } ?: throw DateTimeException("Unable to obtain LocalTime from TemporalAccessor: $t")
    fun dateOrNull() = if (year != null && month != null && day != null) LocalDate.of(year!!, month!!, day!!) else null
    fun get(c: ChronoField): Long? = when (c) {
        ChronoField.YEAR -> year?.toLong(); ChronoField.MONTH_OF_YEAR -> month?.toLong(); ChronoField.DAY_OF_MONTH -> day?.toLong(); ChronoField.DAY_OF_WEEK -> (dow ?: dateOrNull()?.dayOfWeek?.value)?.toLong()
        ChronoField.DAY_OF_YEAR -> dateOrNull()?.dayOfYear?.toLong(); ChronoField.HOUR_OF_DAY -> hours()?.toLong(); ChronoField.MINUTE_OF_HOUR -> minute?.toLong(); ChronoField.MINUTE_OF_DAY -> hours()?.let { it * 60L + (minute ?: 0) }
        ChronoField.SECOND_OF_MINUTE -> second?.toLong(); ChronoField.SECOND_OF_DAY -> hours()?.let { it * 3600L + (minute ?: 0) * 60 + (second ?: 0) }; ChronoField.NANO_OF_SECOND -> nano?.toLong(); ChronoField.MILLI_OF_SECOND -> nano?.let { it / 1_000_000L }
        ChronoField.EPOCH_DAY -> dateOrNull()?.toEpochDay(); ChronoField.INSTANT_SECONDS -> instant?.epochSecond; ChronoField.OFFSET_SECONDS -> offset?.totalSeconds?.toLong()
    }
}
enum class ChronoUnit(internal val seconds: Long, internal val nanos: Long) {
    NANOS(0, 1), MICROS(0, 1000), MILLIS(0, 1_000_000), SECONDS(1, 1_000_000_000L), MINUTES(60, 60_000_000_000L), HOURS(3600, 3_600_000_000_000L), HALF_DAYS(43200, 43_200_000_000_000L), DAYS(86400, 86_400_000_000_000L), WEEKS(604800, 604_800_000_000_000L), MONTHS(2629746, 0), YEARS(31556952, 0);
    val duration: Duration get() = Duration.ofSeconds(seconds)
    fun between(a: TemporalAccessor, b: TemporalAccessor): Long {
        if (this == MONTHS || this == YEARS) { val x = a.fields(); val y = b.fields(); val m = (y.year!! * 12L + y.month!!) - (x.year!! * 12L + x.month!!); val dx = (x.day ?: 1) * 86400L + (x.get(ChronoField.SECOND_OF_DAY) ?: 0); val dy = (y.day ?: 1) * 86400L + (y.get(ChronoField.SECOND_OF_DAY) ?: 0); val f = if (m > 0 && dy < dx) m - 1 else if (m < 0 && dy > dx) m + 1 else m; return if (this == YEARS) f / 12 else f }
        // Days between two moments in a zone follow the calendar, not 24 hours.
        if ((this == DAYS || this == WEEKS) && a is ZonedDateTime && b is ZonedDateTime) { val n = DAYS.between(a.toLocalDateTime(), b.withZoneSameInstant(a.zone).toLocalDateTime()); return if (this == WEEKS) n / 7 else n }
        val (s1, n1) = split(a); val (s2, n2) = split(b)
        var s = s2 - s1; var n = n2 - n1
        if (n < 0) { s--; n += 1_000_000_000 }
        if (seconds > 0) { if (s < 0 && n > 0) s++; return s / seconds }
        return s * (1_000_000_000L / nanos) + n / nanos
    }
    internal companion object {
        fun split(t: TemporalAccessor): Pair<Long, Int> = when (t) {
            is Instant -> t.epochSecond to t.nano; is ZonedDateTime -> t.toEpochSecond() to t.nano; is OffsetDateTime -> t.toEpochSecond() to t.nano
            is LocalDateTime -> t.toEpochSecond(ZoneOffset.UTC) to t.nano; is LocalDate -> t.toEpochDay() * 86400 to 0; is LocalTime -> t.toSecondOfDay().toLong() to t.nano
            else -> throw DateTimeException("Unsupported: $t")
        }
    }
}
object TemporalAdjusters {
    fun firstDayOfMonth() = TemporalAdjuster { it.withDayOfMonth(1) }
    fun lastDayOfMonth() = TemporalAdjuster { it.withDayOfMonth(it.lengthOfMonth()) }
    fun previousOrSame(d: DayOfWeek) = TemporalAdjuster { it.minusDays(((it.dayOfWeek.ordinal - d.ordinal + 7) % 7).toLong()) }
    fun nextOrSame(d: DayOfWeek) = TemporalAdjuster { it.plusDays(((d.ordinal - it.dayOfWeek.ordinal + 7) % 7).toLong()) }
    fun next(d: DayOfWeek) = TemporalAdjuster { it.plusDays(((d.ordinal - it.dayOfWeek.ordinal + 6) % 7 + 1).toLong()) }
}
class WeekFields private constructor(val firstDayOfWeek: DayOfWeek) {
    companion object { val ISO = WeekFields(DayOfWeek.MONDAY); fun of(l: java.util.Locale): WeekFields { val c = platform.Foundation.NSCalendar(platform.Foundation.NSCalendarIdentifierGregorian); c.locale = l.ns; return WeekFields(DayOfWeek.of(((c.firstWeekday.toInt() + 5) % 7) + 1)) } }
}
