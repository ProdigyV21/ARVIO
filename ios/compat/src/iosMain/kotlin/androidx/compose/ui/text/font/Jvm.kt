@file:Suppress("unused", "FunctionName")
package androidx.compose.ui.text.font

private fun android.graphics.Typeface.letters(): Typeface = androidx.compose.ui.text.platform.Typeface(sk ?: font(12f).typeface!!)
fun Typeface(typeface: android.graphics.Typeface): Typeface = typeface.letters()
fun FontFamily(typeface: android.graphics.Typeface): FontFamily = android.graphics.composeFont(typeface) ?: FontFamily(typeface.letters())
