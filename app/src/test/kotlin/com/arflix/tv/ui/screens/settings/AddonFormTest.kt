package com.arflix.tv.ui.screens.settings

import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonType
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Test

class AddonFormTest {
    private val addon = Addon(id = "a", name = "A", version = "1", description = "", isInstalled = true, type = AddonType.CUSTOM)
    private var found: Result<PendingAddonInstall>? = Result.success(PendingAddonInstall(addon))
    private val installed = mutableListOf<Boolean>()

    private fun form() = AddonForm(
        CoroutineScope(Dispatchers.Unconfined),
        find = { found ?: awaitCancellation() },
        install = { _, replace -> installed += replace; Result.success(Unit) },
        close = {},
    )

    private fun AddonForm.link() {
        openLink()
        type("https://example.com/manifest.json")
        check()
    }

    @Test fun `an add-on that is found is added at once`() {
        val form = form()
        form.link()
        assertEquals(AddonView.ADDED, form.view)
        assertEquals(listOf(false), installed)
    }

    @Test fun `another setup of an add-on asks first`() {
        found = Result.success(PendingAddonInstall(addon, listOf(addon.copy(id = "b"))))
        val form = form()
        form.link()
        assertEquals(AddonView.ALREADY, form.view)
        assertEquals(emptyList<Boolean>(), installed)
        form.add(replace = true)
        assertEquals(AddonView.ADDED, form.view)
        assertEquals(listOf(true), installed)
    }

    @Test fun `the link stays after a failure`() {
        found = Result.failure(IOException())
        val form = form()
        form.link()
        assertEquals(AddonView.LINK, form.view)
        assertEquals(AddonProblem.NO_ANSWER, form.problem)
        assertEquals("https://example.com/manifest.json", form.link)
    }

    @Test fun `a page that is no add-on is told apart from no answer`() {
        assertEquals(AddonProblem.NOT_AN_ADDON, addonProblem(MalformedJsonException("html")))
        assertEquals(AddonProblem.NOT_AN_ADDON, addonProblem(NullPointerException()))
        assertEquals(AddonProblem.NO_ANSWER, addonProblem(IOException()))
    }

    @Test fun `an empty link is not looked up`() {
        val form = form()
        form.openLink()
        form.check()
        assertEquals(AddonProblem.EMPTY, form.problem)
        assertEquals(AddonView.LINK, form.view)
    }

    @Test fun `Back stops the search`() {
        found = null
        val form = form()
        form.link()
        assertEquals(AddonView.CHECKING, form.view)
        form.back()
        assertEquals(AddonView.LINK, form.view)
    }
}
