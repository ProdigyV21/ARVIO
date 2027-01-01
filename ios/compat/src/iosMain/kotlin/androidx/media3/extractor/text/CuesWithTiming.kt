package androidx.media3.extractor.text
import androidx.media3.common.C
import androidx.media3.common.text.Cue
/** Lines with the time they show. */
class CuesWithTiming(val cues: List<Cue>, val startTimeUs: Long, val durationUs: Long) { val endTimeUs: Long = if (startTimeUs == C.TIME_UNSET || durationUs == C.TIME_UNSET) C.TIME_UNSET else startTimeUs + durationUs }
