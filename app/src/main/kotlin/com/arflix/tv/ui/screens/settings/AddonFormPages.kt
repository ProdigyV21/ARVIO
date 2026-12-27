package com.arflix.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Link
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.needsConfiguration
import com.arflix.tv.data.model.settingsPageUrl
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupCard
import com.arflix.tv.ui.components.setup.SetupFact
import com.arflix.tv.ui.components.setup.SetupField
import com.arflix.tv.ui.components.setup.SetupMood
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupTextKind
import java.text.NumberFormat
import java.util.Locale

/** What the pages of [AddonForm] need from outside. */
internal class AddonFormActions(
    val touch: Boolean,
    val locale: Locale,
    /** The text on the clipboard, null when there is none. */
    val clipboard: (() -> String)?,
    val onBrowse: () -> Unit,
    /** Opens the add-on's own settings page. */
    val onSetUp: (Addon) -> Unit,
    val onDone: () -> Unit,
)

@Composable
internal fun addonFormPage(form: AddonForm, actions: AddonFormActions): SetupPage {
    val label = stringResource(R.string.addon_form)
    return when (form.view) {
        AddonView.WAY -> SetupPage(
            id = "way", label = label, step = 0,
            title = stringResource(R.string.addon_form_way),
            about = stringResource(R.string.addon_form_way_about),
            cards = listOf(
                SetupCard("browse", Icons.Default.Explore, stringResource(R.string.addon_form_browse), stringResource(R.string.addon_form_browse_about), onClick = actions.onBrowse),
                SetupCard("link", Icons.Default.Link, stringResource(R.string.addon_form_link), stringResource(R.string.addon_form_link_about), onClick = form::openLink),
            ),
            note = stringResource(R.string.settings_addon_install_trust),
        )
        AddonView.LINK -> linkPage(form, actions, label)
        AddonView.CHECKING -> SetupPage(
            id = "checking", label = label, step = 1, mood = SetupMood.BUSY,
            title = stringResource(R.string.addon_form_checking),
            buttons = listOf(SetupButton("cancel", stringResource(R.string.cancel)) { form.back() }),
        )
        AddonView.ALREADY -> SetupPage(
            id = "already", label = label, step = 1,
            title = stringResource(R.string.settings_addon_already_installed_title, form.addon?.name.orEmpty()),
            about = stringResource(R.string.settings_addon_already_installed_message),
            buttons = listOf(
                SetupButton("replace", stringResource(R.string.settings_addon_replace_existing), main = true) { form.add(replace = true) },
                SetupButton("both", stringResource(R.string.settings_addon_keep_both)) { form.add(replace = false) },
            ),
        )
        AddonView.ADDED -> addedPage(form.addon, actions, label)
    }
}

@Composable
private fun linkPage(form: AddonForm, actions: AddonFormActions, label: String): SetupPage {
    val problem = form.problem
    return SetupPage(
        id = "link-$problem", label = label, step = 1,
        mood = if (problem == null) SetupMood.NONE else SetupMood.PROBLEM,
        title = stringResource(
            when (problem) {
                null -> R.string.addon_form_link_title
                AddonProblem.EMPTY -> R.string.setup_missing
                AddonProblem.NO_ANSWER -> R.string.setup_no_answer
                AddonProblem.NOT_AN_ADDON -> R.string.addon_form_no_addon
            }
        ),
        about = when (problem) {
            null -> stringResource(R.string.addon_form_link_help)
            AddonProblem.EMPTY -> stringResource(R.string.setup_missing_about, stringResource(R.string.addon_form_link_label))
            AddonProblem.NO_ANSWER -> stringResource(R.string.setup_no_answer_about)
            AddonProblem.NOT_AN_ADDON -> stringResource(R.string.addon_form_no_addon_about)
        },
        fields = listOf(
            SetupField(
                "link", stringResource(R.string.addon_form_link_label), form.link,
                hint = "https://example.com/manifest.json", kind = SetupTextKind.ADDRESS, onChange = form::type,
            )
        ),
        buttons = listOfNotNull(
            SetupButton("check", stringResource(if (problem == null) R.string.setup_check_add else R.string.setup_try_again), main = true) { form.check() },
            // A phone pastes in the field itself.
            if (!actions.touch && actions.clipboard != null) {
                SetupButton("paste", stringResource(R.string.setup_paste)) { form.type(actions.clipboard.invoke().trim()) }
            } else null,
        ),
        note = stringResource(R.string.settings_addon_install_trust),
        firstFocus = "link",
    )
}

@Composable
private fun addedPage(addon: Addon?, actions: AddonFormActions, label: String): SetupPage {
    if (addon == null) return SetupPage("added", label, 2, "")
    val needsSetup = addon.needsConfiguration && addon.settingsPageUrl != null
    val manifest = addon.manifest
    val gives = manifest?.resources.orEmpty().map { it.name }.toSet().let { names ->
        listOfNotNull(
            if ("stream" in names) stringResource(R.string.addon_form_gives_videos) else null,
            if ("subtitles" in names) stringResource(R.string.addon_form_gives_subtitles) else null,
        ).joinToString(", ")
    }
    val rows = manifest?.catalogs.orEmpty().size
    return SetupPage(
        id = "added", label = label, step = 2,
        mood = if (needsSetup) SetupMood.PROBLEM else SetupMood.GOOD,
        title = if (needsSetup) stringResource(R.string.settings_addon_setup_first, addon.name) else stringResource(R.string.addon_form_added, addon.name),
        about = if (needsSetup) stringResource(R.string.addon_form_setup_about) else addon.description,
        facts = listOfNotNull(
            if (gives.isNotEmpty()) SetupFact(gives, stringResource(R.string.addon_form_fact_gives)) else null,
            if (rows > 0) SetupFact(NumberFormat.getIntegerInstance(actions.locale).format(rows), stringResource(R.string.addon_form_fact_rows)) else null,
        ),
        buttons = listOfNotNull(
            if (needsSetup) SetupButton("setup", stringResource(R.string.settings_addon_setup), main = true) { actions.onSetUp(addon) } else null,
            SetupButton("done", stringResource(R.string.setup_done), main = !needsSetup, onClick = actions.onDone),
        ),
        firstFocus = if (needsSetup) "setup" else "done",
    )
}
