package com.arflix.tv.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.arflix.tv.R

/**
 * Bundled Inter font family.
 *
 * Uses these files in `app/src/main/res/font/`:
 * - `Inter-VariableFont_opsz_wght.ttf` (normal)
 * - `Inter-Italic-VariableFont_opsz_wght.ttf` (italic)
 */
val InterFontFamily = FontFamily(
    Font(R.font.inter_variablefont_opsz_wght, weight = FontWeight.Normal),
    Font(R.font.inter_variablefont_opsz_wght, weight = FontWeight.Medium),
    Font(R.font.inter_variablefont_opsz_wght, weight = FontWeight.SemiBold),
    Font(R.font.inter_variablefont_opsz_wght, weight = FontWeight.Bold),
    Font(R.font.inter_variablefont_opsz_wght, weight = FontWeight.Black),
)

/**
 * Inter with its weights drawn for real. [InterFontFamily] lists the variable font once per weight
 * without setting the weight axis, so its medium and bold look like regular. Use this one where a
 * heading has to stand out. Android 7 has no variable fonts and shows regular there.
 */
@OptIn(ExperimentalTextApi::class)
val InterHeadingFontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            R.font.inter_variablefont_opsz_wght,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
        )
    }
)
