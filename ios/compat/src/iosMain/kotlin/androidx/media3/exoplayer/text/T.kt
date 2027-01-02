@file:Suppress("unused")
package androidx.media3.exoplayer.text
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
interface TextOutput { fun onCues(cueGroup: CueGroup); @Deprecated("") fun onCues(cues: List<Cue>) {} }
/** A line of a subtitle file with its time. */
class TimedCues(val startUs: Long, val endUs: Long, val cues: List<Cue>) { val text: String get() = cues.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotEmpty() }.joinToString("\n") }
