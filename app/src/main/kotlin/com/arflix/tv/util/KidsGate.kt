package com.arflix.tv.util

import com.arflix.tv.data.model.Profile

/**
 * What a kids profile's parent PIN guards on this device: leaving that profile for one with fewer
 * limits, adding or managing profiles, and Settings. Watching never asks for it.
 */
internal object KidsGate {

    /** The kids profile that was used last here and has a parent PIN, or null when nothing is guarded. */
    fun guarding(profiles: List<Profile>, lastProfileId: String?): Profile? =
        profiles.firstOrNull { it.id == lastProfileId }?.takeIf(::isGuarded)

    fun isGuarded(profile: Profile?): Boolean = profile?.isKidsProfile == true && !profile.parentPin.isNullOrEmpty()

    /**
     * Whether opening [target] from [guard] needs the parent PIN. A profile with a PIN of its own is
     * already closed to a child, and another kids profile that is at least as strict is no way out.
     */
    fun needsParent(guard: Profile?, target: Profile): Boolean {
        if (guard == null || guard.id == target.id) return false
        if (target.isLocked && !target.pin.isNullOrEmpty()) return false
        val from = guard.kidsLevel ?: return false
        val to = target.kidsLevel ?: return true
        return to.maxAge > from.maxAge
    }
}
