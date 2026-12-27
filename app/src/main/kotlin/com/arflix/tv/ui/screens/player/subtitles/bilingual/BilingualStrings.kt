package com.arflix.tv.ui.screens.player.subtitles.bilingual

import androidx.annotation.StringRes
import com.arflix.tv.R
import com.arflix.tv.util.uiText
import java.util.Locale

/**
 * Interface strings of the bilingual feature in the app's own language. The feature runs partly
 * outside Compose, so its call sites keep the English text and it is looked up here.
 */
object BilingualStrings {
    fun isTraditional(l: Locale = Locale.getDefault()): Boolean =
        l.script.equals("Hant", true) || l.country.uppercase() in setOf("TW", "HK", "MO")

    fun get(en: String): String = resourceFor(en)?.let { uiText(en, it) } ?: en

    @StringRes
    private fun resourceFor(en: String): Int? = when (en) {
        "Subtitles in two languages" -> R.string.subtitles_two_languages
        "Off" -> R.string.off
        "Auto" -> R.string.auto
        "Merge" -> R.string.bi_merge
        "AI Translate" -> R.string.bi_ai_translate
        "Close" -> R.string.close
        "No AI is set up for translation. Add a Gemini/Groq key in Settings → AI Subtitles, or turn on a custom model below; until then only the original subtitle can be shown." -> R.string.bi_no_ai
        "This video has no embedded text subtitle that AI can translate (image subtitles such as PGS can't be read). Pick another source or a normal subtitle track." -> R.string.bi_no_embedded_text
        "Turn on Bilingual AI Translation for this video" -> R.string.bi_turn_on_ai
        "Primary" -> R.string.bi_primary
        "Bilingual subtitles on" -> R.string.bi_enabled
        "Shows two languages at once using the Generation mode below. Off = ARVIO's normal subtitles (a subtitle you pick from the normal list is always respected). Display mode further down is separate: it only decides which of the two lines are shown." -> R.string.bi_intro
        "Generation mode" -> R.string.bi_mode
        "Auto: merge two existing text subtitles when they line up (no AI); otherwise translate the missing language with Gemini/Groq." -> R.string.bi_auto_desc
        "Merge: only combine existing subtitle tracks. AI is never called — if a language is missing you'll get a notice and can pick tracks below." -> R.string.bi_merge_desc
        "AI Translate: always translate the primary track with Gemini/Groq, even if the other language exists. On API errors the primary stays on screen." -> R.string.bi_ai_desc
        "Primary track (this video)" -> R.string.bi_track_primary
        "Automatic" -> R.string.live_guide_fix_automatic
        "Secondary track to merge (this video)" -> R.string.bi_track_secondary
        "Turn on bilingual for this video" -> R.string.bi_turn_on
        "Primary subtitle language" -> R.string.bi_language_primary
        "Secondary subtitle language" -> R.string.bi_language_secondary
        "Primary and secondary are the same language — only one line would be shown. Pick a different secondary language." -> R.string.bi_same_language
        "Display mode" -> R.string.bi_display_mode
        "Bilingual" -> R.string.bi_both
        "%s only" -> R.string.bi_only
        "Basic" -> R.string.bi_basic
        "%s on top" -> R.string.bi_on_top
        "Gap between languages" -> R.string.bi_gap
        "Group position (from bottom)" -> R.string.bi_position
        "%s size" -> R.string.bi_size
        "%s color" -> R.string.bi_color
        "Advanced settings" -> R.string.bi_advanced
        "%s (primary)" -> R.string.bi_name_primary
        "%s (secondary)" -> R.string.bi_name_secondary
        "Reset bilingual style to defaults" -> R.string.bi_reset
        "Applies to the bilingual layer (Smart Bilingual or AI Translation). Normal subtitle tracks keep ARVIO's own subtitle style. ARVIO's own \"Secondary subtitle language\" (subtitle search filter) is a different setting." -> R.string.bi_style_hint
        "Preview" -> R.string.bi_preview
        "Subtitles Off" -> R.string.mplayer_subtitles_off
        "Show" -> R.string.custom_ai_show
        "Extra vertical offset" -> R.string.bi_offset
        "Bold" -> R.string.settings_value_bold
        "Font (tap to change)" -> R.string.bi_font
        "System" -> R.string.settings_group_system
        "Outline" -> R.string.settings_value_outline
        "Outline color" -> R.string.bi_outline_color
        "Shadow" -> R.string.bi_shadow
        "Background box" -> R.string.bi_background
        " (addon)" -> R.string.bi_addon_suffix
        "%s · merging %s + %s (no AI)" -> R.string.bi_status_merging
        "%s · %s + AI %s" -> R.string.bi_status_ai
        "%s · %s only — %s" -> R.string.bi_status_only
        "Bilingual: merging embedded %s subtitles (no AI)" -> R.string.bi_notice_merging
        "Bilingual: merging %s — the track doesn't say Simplified or Traditional" -> R.string.bi_notice_ambiguous
        "Bilingual: no embedded %s track — translating with AI" -> R.string.bi_notice_ai_missing
        "Bilingual: embedded %s track doesn't line up — switched to AI translation" -> R.string.bi_notice_ai_unaligned
        "Bilingual: embedded %s track is an image subtitle — translating with AI" -> R.string.bi_notice_ai_image
        "Bilingual: no embedded %s track and no AI key — showing one language. Add a Gemini/Groq key to translate." -> R.string.bi_notice_no_key
        "Bilingual: embedded %s track doesn't line up and no AI key is set — showing one language" -> R.string.bi_notice_unaligned_no_key
        "Bilingual: primary and secondary are both %s — choose a different language in Bilingual settings" -> R.string.bi_notice_same
        "Bilingual: this video has no readable text subtitle (image subtitles can't be used)" -> R.string.bi_notice_no_text
        "Bilingual: keeping the subtitle you picked" -> R.string.bi_notice_kept
        "Merge mode: no embedded %s text track to merge (AI is off in this mode). Pick the tracks in Subtitles → Subtitles in two languages." -> R.string.bi_notice_merge_missing
        "Merge mode: the %s track doesn't line up with the primary (AI is off in this mode). Pick other tracks in Subtitles → Subtitles in two languages." -> R.string.bi_notice_merge_unaligned
        "AI Translate mode: translating into %s" -> R.string.bi_notice_ai_forced
        "AI Translate mode needs a Gemini/Groq key (Settings → AI Subtitles) — showing one language" -> R.string.bi_notice_ai_no_key
        "Restarting stream for bilingual subtitles…" -> R.string.bi_notice_restart
        "None" -> R.string.settings_value_none
        "Thin" -> R.string.bi_thin
        "Medium" -> R.string.settings_value_medium
        "Thick" -> R.string.bi_thick
        else -> null
    }
}

/** Localized bilingual-UI string (see [BilingualStrings]). Texts with a value hold a format mark. */
fun bt(en: String): String = BilingualStrings.get(en)
