package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arflix.tv.data.model.Addon
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import retrofit2.HttpException

internal enum class AddonView { WAY, LINK, CHECKING, ALREADY, ADDED }

internal enum class AddonProblem { EMPTY, NO_ANSWER, NOT_AN_ADDON }

internal fun addonProblem(error: Throwable): AddonProblem = when {
    error is HttpException && (error.code() == 429 || error.code() >= 500) -> AddonProblem.NO_ANSWER
    // Gson counts a page that is no JSON as a reading error.
    error is MalformedJsonException -> AddonProblem.NOT_AN_ADDON
    error is IOException -> AddonProblem.NO_ANSWER
    else -> AddonProblem.NOT_AN_ADDON
}

/** Where adding an add-on by its link stands. */
@Stable
internal class AddonForm(
    private val scope: CoroutineScope,
    /** The add-on behind a link, with the setups of it that are already here. */
    private val find: suspend (String) -> Result<PendingAddonInstall>,
    /** Installs it, in place of the ones already here or next to them. */
    private val install: suspend (PendingAddonInstall, replace: Boolean) -> Result<Unit>,
    private val close: () -> Unit,
) {
    var view by mutableStateOf(AddonView.WAY)
        private set
    var link by mutableStateOf("")
        private set
    var problem by mutableStateOf<AddonProblem?>(null)
        private set
    var found by mutableStateOf<PendingAddonInstall?>(null)
        private set
    val addon: Addon? get() = found?.addon
    private var job: Job? = null

    fun openLink() {
        view = AddonView.LINK
    }

    fun type(text: String) {
        link = text
    }

    fun check() {
        if (link.isBlank()) {
            problem = AddonProblem.EMPTY
            return
        }
        view = AddonView.CHECKING
        job = scope.launch {
            find(link.trim()).fold(
                onSuccess = {
                    found = it
                    problem = null
                    if (it.existing.isEmpty()) put(it, replace = false) else view = AddonView.ALREADY
                },
                onFailure = ::fail,
            )
        }
    }

    fun add(replace: Boolean) {
        val pending = found ?: return
        view = AddonView.CHECKING
        job = scope.launch { put(pending, replace) }
    }

    private suspend fun put(pending: PendingAddonInstall, replace: Boolean) {
        install(pending, replace).fold(onSuccess = { view = AddonView.ADDED }, onFailure = ::fail)
    }

    private fun fail(error: Throwable) {
        problem = addonProblem(error)
        view = AddonView.LINK
    }

    fun back() {
        when (view) {
            AddonView.WAY, AddonView.ADDED -> close()
            AddonView.LINK -> view = AddonView.WAY
            AddonView.CHECKING -> {
                job?.cancel()
                view = AddonView.LINK
            }
            AddonView.ALREADY -> view = AddonView.LINK
        }
    }
}
