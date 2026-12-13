package com.arflix.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.arflix.tv.util.InAppReview
import com.arflix.tv.util.PlayReviewPrompt
import com.arflix.tv.util.findActivity
import kotlinx.coroutines.delay

/**
 * Play build: asks for a Play review on a calm screen (Home or a details page) once
 * [PlayReviewPrompt] says the user has had enough good playbacks. Never over the player.
 */
@Composable
fun PlayReviewPromptEffect(navController: NavHostController) {
    if (!InAppReview.AVAILABLE) return
    val context = LocalContext.current
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?')
    LaunchedEffect(route) {
        if (route == null || !(route == "home" || route.startsWith("details/"))) return@LaunchedEffect
        // Let the screen settle first; leaving it within this time cancels the ask.
        delay(2_000)
        if (!PlayReviewPrompt.claimDue(context)) return@LaunchedEffect
        val activity = context.findActivity() ?: return@LaunchedEffect
        InAppReview.launch(activity) { launched -> if (launched) PlayReviewPrompt.markAsked(context) }
    }
}
