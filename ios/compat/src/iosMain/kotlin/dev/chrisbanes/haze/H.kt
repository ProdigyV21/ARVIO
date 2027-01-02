@file:Suppress("unused", "UNUSED_PARAMETER")
package dev.chrisbanes.haze
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
/** The app passes this along but blurs nothing with it today. */
class HazeState
class HazeStyle(val backgroundColor: Color = Color.Unspecified)
fun Modifier.haze(state: HazeState, style: HazeStyle? = null): Modifier = this
fun Modifier.hazeChild(state: HazeState, style: HazeStyle? = null): Modifier = this
