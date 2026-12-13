package com.arflix.tv.util

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Google Play In-App Review (Play build only). Play decides whether the card is actually shown
 * (quota per user), so a finished flow says nothing about whether the user saw it or rated.
 */
internal object InAppReview {
    const val AVAILABLE = true

    fun launch(activity: Activity, onFinished: (launched: Boolean) -> Unit) {
        val manager = runCatching { ReviewManagerFactory.create(activity) }.getOrElse {
            onFinished(false)
            return
        }
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (!request.isSuccessful || activity.isFinishing || activity.isDestroyed) {
                onFinished(false)
                return@addOnCompleteListener
            }
            manager.launchReviewFlow(activity, request.result).addOnCompleteListener { onFinished(true) }
        }
    }
}
