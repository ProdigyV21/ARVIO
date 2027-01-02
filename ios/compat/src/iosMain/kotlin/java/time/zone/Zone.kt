package java.time.zone
class ZoneRulesException(m: String) : java.time.DateTimeException(m)
class ZoneRules internal constructor(private val z: java.time.ZoneId) { fun getOffset(i: java.time.Instant) = z.offsetAt(i.epochSecond); fun getOffset(l: java.time.LocalDateTime) = z.offsetFor(l.toEpochSecond(java.time.ZoneOffset.UTC)) }
