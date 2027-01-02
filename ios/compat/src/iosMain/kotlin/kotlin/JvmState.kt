@file:Suppress("unused")
package kotlin

import androidx.savedstate.SavedState
import androidx.savedstate.read

// Android's SavedState is a Bundle: what a screen was opened with.
fun SavedState.getString(k: String): String? = read { if (contains(k)) getStringOrNull(k) else null }
fun SavedState.getString(k: String, d: String): String = getString(k) ?: d
fun SavedState.getInt(k: String, d: Int = 0): Int = read { if (contains(k)) getIntOrNull(k) ?: d else d }
fun SavedState.getLong(k: String, d: Long = 0): Long = read { if (contains(k)) getLongOrNull(k) ?: d else d }
fun SavedState.getFloat(k: String, d: Float = 0f): Float = read { if (contains(k)) getFloatOrNull(k) ?: d else d }
fun SavedState.getBoolean(k: String, d: Boolean = false): Boolean = read { if (contains(k)) getBooleanOrNull(k) ?: d else d }
fun SavedState.containsKey(k: String): Boolean = read { contains(k) }
