package com.arflix.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Router
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvSourceTestResult
import com.arflix.tv.data.repository.TvListKind
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupCard
import com.arflix.tv.ui.components.setup.SetupFact
import com.arflix.tv.ui.components.setup.SetupField
import com.arflix.tv.ui.components.setup.SetupMood
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupRow
import com.arflix.tv.ui.components.setup.SetupTextKind
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/** What the pages of [TvListSetup] need from outside. */
internal class TvListPageActions(
    val touch: Boolean,
    val locale: Locale,
    val streamsLabel: String,
    /** The text on the clipboard, null when there is none. */
    val clipboard: (() -> String)?,
    val onStreams: () -> Unit,
    val onGroups: () -> Unit,
    val onWatchTv: () -> Unit,
)

@Composable
internal fun tvListPage(setup: TvListSetup, actions: TvListPageActions): SetupPage {
    val label = stringResource(if (setup.isChange) R.string.tv_list_change else R.string.tv_list_add)
    return when (setup.view) {
        TvListView.KIND -> kindPage(setup, actions, label)
        TvListView.PASTE -> pastePage(setup, label)
        TvListView.FIELDS -> fieldsPage(setup, actions, label)
        TvListView.MORE -> morePage(setup, actions, label)
        TvListView.CHECKING -> SetupPage(
            id = "checking", label = label, step = 1, mood = SetupMood.BUSY,
            title = stringResource(R.string.tv_list_checking),
            about = stringResource(R.string.tv_list_checking_about),
            buttons = listOf(SetupButton("cancel", stringResource(R.string.cancel)) { setup.back() }),
        )
        TvListView.FOUND -> foundPage(setup, actions, label)
        TvListView.NAME -> SetupPage(
            id = "name", label = label, step = 2,
            title = stringResource(R.string.tv_list_name_title),
            fields = listOf(SetupField("name", stringResource(R.string.tv_list_name), setup.draft.name) { setup.change(setup.draft.copy(name = it)) }),
            buttons = listOf(SetupButton("done", stringResource(R.string.setup_done), main = true) { setup.back() }),
        )
    }
}

@Composable
private fun kindPage(setup: TvListSetup, actions: TvListPageActions, label: String) = SetupPage(
    id = "kind", label = label, step = 0,
    title = stringResource(R.string.tv_list_kind_title),
    about = stringResource(R.string.tv_list_kind_about),
    cards = listOfNotNull(
        SetupCard("login", Icons.Default.Person, stringResource(R.string.tv_list_kind_login), stringResource(R.string.tv_list_kind_login_about)) {
            setup.choose(TvListKind.LOGIN)
        },
        SetupCard("link", Icons.Default.Link, stringResource(R.string.tv_list_kind_link), stringResource(R.string.tv_list_kind_link_about)) {
            setup.choose(TvListKind.LINK)
        },
        SetupCard("portal", Icons.Default.Router, stringResource(R.string.tv_list_kind_portal), stringResource(R.string.tv_list_kind_portal_about)) {
            setup.choose(TvListKind.PORTAL)
        },
        if (actions.touch) {
            SetupCard("paste", Icons.Default.ContentPaste, stringResource(R.string.tv_list_paste), stringResource(R.string.tv_list_paste_about), extra = true) {
                setup.pasteMessage(actions.clipboard?.invoke().orEmpty())
            }
        } else null,
    ),
    note = if (actions.touch) "" else stringResource(R.string.setup_phone_later),
    firstFocus = when (setup.draft.kind) {
        TvListKind.LOGIN -> "login"
        TvListKind.LINK -> "link"
        TvListKind.PORTAL -> "portal"
    },
)

@Composable
private fun pastePage(setup: TvListSetup, label: String) = SetupPage(
    id = "paste", label = label, step = 0,
    mood = if (setup.messageUnreadable) SetupMood.PROBLEM else SetupMood.NONE,
    title = stringResource(if (setup.messageUnreadable) R.string.tv_list_paste_failed else R.string.tv_list_paste),
    about = stringResource(if (setup.messageUnreadable) R.string.tv_list_paste_failed_about else R.string.tv_list_paste_here),
    fields = listOf(
        SetupField("message", stringResource(R.string.tv_list_message), setup.message, multiline = true) { setup.message = it }
    ),
    buttons = listOf(SetupButton("read", stringResource(R.string.setup_continue), main = true) { setup.readMessage() }),
)

@Composable
private fun fieldsPage(setup: TvListSetup, actions: TvListPageActions, label: String): SetupPage {
    val draft = setup.draft
    val problem = setup.problem
    val parts = tvListParts(draft.kind)
    val names = parts.map { partName(it, draft.kind) }
    val missing = if (setup.showsMissing) draft.missing else emptyList()
    val (title, about) = when {
        missing.isNotEmpty() -> stringResource(R.string.setup_missing) to
            stringResource(R.string.setup_missing_about, missing.joinToString(", ") { names[parts.indexOf(it)] })
        problem != null -> problemText(problem, draft.kind, actions.locale)
        else -> stringResource(R.string.tv_list_fields_title) to stringResource(
            when (draft.kind) {
                TvListKind.LOGIN -> R.string.tv_list_fields_login
                TvListKind.LINK -> R.string.tv_list_fields_link
                TvListKind.PORTAL -> R.string.tv_list_fields_portal
            }
        )
    }
    val failed = problem != null && missing.isEmpty()
    return SetupPage(
        // Another outcome is another page, so the remote starts where the next step is.
        id = "fields-${draft.kind}-${problem?.let { it::class.simpleName }}-${missing.firstOrNull()}",
        label = label, step = 1,
        mood = if (failed || missing.isNotEmpty()) SetupMood.PROBLEM else SetupMood.NONE,
        title = title,
        about = about,
        fields = parts.mapIndexed { index, part ->
            SetupField(
                id = part.name,
                label = names[index],
                value = draft.part(part),
                hint = when (part) {
                    TvListPart.ADDRESS -> when (draft.kind) {
                        TvListKind.LOGIN -> "http://tv.example.com:8080"
                        TvListKind.LINK -> "https://example.com/list.m3u"
                        TvListKind.PORTAL -> "http://portal.example.com/c/"
                    }
                    TvListPart.MAC -> "00:1A:79:12:34:56"
                    else -> ""
                },
                kind = if (part == TvListPart.ADDRESS) SetupTextKind.ADDRESS else SetupTextKind.TEXT,
                // After a refused login the mistake has to be visible.
                hidden = part == TvListPart.PASSWORD && !failed,
                good = part == TvListPart.ADDRESS && problem == IptvSourceTestResult.LoginRefused && draft.kind == TvListKind.LOGIN,
            ) { setup.type(part, it) }
        },
        buttons = listOfNotNull(
            SetupButton(
                "check",
                stringResource(if (failed) R.string.setup_try_again else if (setup.isChange) R.string.setup_check_save else R.string.setup_check_add),
                main = true,
            ) { setup.check() },
            if (failed) SetupButton("anyway", stringResource(if (setup.isChange) R.string.setup_save_anyway else R.string.setup_add_anyway)) { setup.addAnyway() } else null,
            SetupButton("more", stringResource(R.string.setup_more_options)) { setup.openMore() },
            // A phone pastes in the field itself.
            if (!actions.touch && actions.clipboard != null) SetupButton("paste", stringResource(R.string.setup_paste)) {
                val text = actions.clipboard.invoke()
                if (!setup.useMessage(text)) setup.type(draft.missing.firstOrNull() ?: TvListPart.ADDRESS, text.trim())
            } else null,
        ),
        note = if (failed || actions.touch) "" else stringResource(R.string.tv_list_more_note),
        firstFocus = when {
            missing.isNotEmpty() -> missing.first().name
            problem == IptvSourceTestResult.LoginRefused && draft.kind == TvListKind.LOGIN -> TvListPart.PASSWORD.name
            problem == IptvSourceTestResult.Paused || problem is IptvSourceTestResult.Ended -> "check"
            else -> parts.first().name
        },
    )
}

@Composable
private fun partName(part: TvListPart, kind: TvListKind): String = stringResource(
    when (part) {
        TvListPart.ADDRESS -> when (kind) {
            TvListKind.LOGIN -> R.string.tv_list_server
            TvListKind.LINK -> R.string.tv_list_link
            TvListKind.PORTAL -> R.string.tv_list_portal
        }
        TvListPart.USER -> R.string.settings_label_username
        TvListPart.PASSWORD -> R.string.settings_label_password
        TvListPart.MAC -> R.string.settings_stalker_label_mac
    }
)

@Composable
private fun problemText(problem: IptvSourceTestResult, kind: TvListKind, locale: Locale): Pair<String, String> = when (problem) {
    IptvSourceTestResult.LoginRefused -> if (kind == TvListKind.LINK) {
        stringResource(R.string.tv_list_link_refused) to stringResource(R.string.tv_list_link_refused_about)
    } else {
        stringResource(R.string.setup_login_refused) to stringResource(R.string.setup_login_refused_about)
    }
    is IptvSourceTestResult.Ended -> stringResource(R.string.tv_list_ended) to (
        problem.sinceMs?.let { stringResource(R.string.tv_list_ended_on, longDate(it, locale)) } ?: stringResource(R.string.tv_list_switched_off)
    )
    IptvSourceTestResult.NotAList -> stringResource(R.string.tv_list_not_a_list) to stringResource(R.string.tv_list_not_a_list_about)
    IptvSourceTestResult.Paused -> stringResource(R.string.tv_list_paused) to stringResource(R.string.tv_list_paused_about)
    IptvSourceTestResult.Unreachable -> stringResource(R.string.setup_no_answer) to stringResource(R.string.setup_no_answer_about)
    IptvSourceTestResult.NoChannels, is IptvSourceTestResult.Works ->
        stringResource(R.string.tv_list_no_channels) to stringResource(
            if (kind == TvListKind.PORTAL) R.string.tv_list_no_channels_portal else R.string.tv_list_no_channels_about
        )
}

@Composable
private fun morePage(setup: TvListSetup, actions: TvListPageActions, label: String): SetupPage {
    val draft = setup.draft
    return SetupPage(
        id = "more", label = label, step = 1,
        title = stringResource(R.string.setup_more_options),
        about = stringResource(R.string.tv_list_more_about),
        fields = listOfNotNull(
            if (draft.kind == TvListKind.PORTAL) null else {
                SetupField("guide", stringResource(R.string.tv_list_guide_address), draft.guide, hint = stringResource(R.string.tv_list_guide_hint), kind = SetupTextKind.ADDRESS) {
                    setup.change(setup.draft.copy(guide = it))
                }
            },
            SetupField("backups", stringResource(R.string.tv_list_backups), draft.backups, kind = SetupTextKind.ADDRESS, multiline = true) {
                setup.change(setup.draft.copy(backups = it))
            },
        ),
        rows = listOf(
            SetupRow.Choice("streams", stringResource(R.string.tv_list_streams_at_once), actions.streamsLabel, actions.onStreams),
            SetupRow.Switch("live", stringResource(R.string.tv_list_show_channels), draft.liveTv) { setup.change(setup.draft.copy(liveTv = !setup.draft.liveTv)) },
            SetupRow.Switch("films", stringResource(R.string.tv_list_show_films), draft.films) { setup.change(setup.draft.copy(films = !setup.draft.films)) },
            SetupRow.Switch("series", stringResource(R.string.tv_list_show_series), draft.series) { setup.change(setup.draft.copy(series = !setup.draft.series)) },
        ),
        buttons = listOf(SetupButton("done", stringResource(R.string.setup_done), main = true) { setup.back() }),
    )
}

@Composable
private fun foundPage(setup: TvListSetup, actions: TvListPageActions, label: String): SetupPage {
    val draft = setup.draft
    val found = setup.contents ?: return SetupPage("found", label, 2, "")
    val number = NumberFormat.getIntegerInstance(actions.locale)
    val about = listOfNotNull(
        draft.host.takeIf { it.isNotEmpty() },
        found.validUntilMs?.let { stringResource(R.string.tv_list_valid_until, longDate(it, actions.locale)) },
        found.streamsAtOnce?.let { if (it == 1) stringResource(R.string.tv_list_one_stream) else stringResource(R.string.tv_list_streams, number.format(it)) },
    ).joinToString(", ")
    val hasCatalog = draft.kind != TvListKind.LINK || found.films != null || found.series != null
    val showsCatalog = draft.films || draft.series
    return SetupPage(
        id = "found", label = label, step = 2, mood = SetupMood.GOOD,
        title = stringResource(R.string.tv_list_works),
        about = about,
        facts = listOfNotNull(
            SetupFact(number.format(found.channels), stringResource(R.string.tv_list_fact_channels)),
            found.films?.let { SetupFact(number.format(it), stringResource(R.string.tv_list_fact_films)) },
            found.series?.let { SetupFact(number.format(it), stringResource(R.string.tv_list_fact_series)) },
            when {
                found.guideDays != null -> SetupFact(number.format(found.guideDays), stringResource(R.string.tv_list_fact_guide_days))
                found.hasGuide != null -> SetupFact(
                    stringResource(if (found.hasGuide) R.string.tv_list_guide_included else R.string.tv_list_guide_none),
                    stringResource(R.string.tv_list_fact_guide),
                )
                else -> null
            },
        ),
        rows = listOfNotNull(
            SetupRow.Choice("name", stringResource(R.string.tv_list_name), draft.name) { setup.openName() },
            if (hasCatalog) SetupRow.Switch("catalog", stringResource(R.string.tv_list_show_catalog), showsCatalog) {
                setup.change(setup.draft.copy(films = !showsCatalog, series = !showsCatalog))
            } else null,
            if (found.groups > 1) SetupRow.Choice(
                "groups", stringResource(R.string.tv_list_choose_groups),
                if (setup.isChange) "" else stringResource(R.string.tv_list_all_groups, number.format(found.groups)),
            ) { setup.finish(actions.onGroups) } else null,
        ),
        buttons = listOf(
            SetupButton("watch", stringResource(R.string.tv_list_watch), main = true) { setup.finish(actions.onWatchTv) },
            SetupButton("done", stringResource(R.string.setup_done)) { setup.finish() },
        ),
        firstFocus = if (setup.isChange) "done" else "watch",
    )
}

private fun longDate(ms: Long, locale: Locale): String = DateFormat.getDateInstance(DateFormat.LONG, locale).format(Date(ms))
