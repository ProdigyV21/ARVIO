package com.arflix.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.HomeServerSignInProblem
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupCard
import com.arflix.tv.ui.components.setup.SetupFact
import com.arflix.tv.ui.components.setup.SetupField
import com.arflix.tv.ui.components.setup.SetupMood
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupRow
import com.arflix.tv.ui.components.setup.SetupTextKind
import java.text.NumberFormat
import java.util.Locale

/** The page of [setup] to show. [onOpenSignIn] opens the sign-in page of the code, null on a TV. */
@Composable
internal fun serverPage(setup: ServerSetup, locale: Locale, onOpenSignIn: ((String) -> Unit)?): SetupPage {
    val label = stringResource(if (setup.isChange) R.string.server_change else R.string.server_add)
    return when (setup.view) {
        ServerView.BRAND -> SetupPage(
            id = "brand", label = label, step = 0,
            title = stringResource(R.string.server_brand_title),
            about = stringResource(R.string.server_brand_about),
            cards = ServerBrand.entries.map { brand ->
                SetupCard(
                    brand.name, Icons.Default.Dns, brand.label,
                    stringResource(
                        when (brand) {
                            ServerBrand.PLEX -> R.string.server_brand_plex
                            ServerBrand.JELLYFIN, ServerBrand.EMBY -> R.string.server_brand_login
                            ServerBrand.SILO -> R.string.server_brand_silo
                        }
                    ),
                ) { setup.choose(brand) }
            },
            firstFocus = setup.draft.brand.name,
        )
        ServerView.FIELDS -> fieldsPage(setup, label)
        ServerView.CODE -> codePage(setup, label, onOpenSignIn)
        ServerView.CHECKING -> SetupPage(
            id = "checking", label = label, step = 1, mood = SetupMood.BUSY,
            title = stringResource(R.string.server_checking),
            about = stringResource(R.string.server_checking_about),
            buttons = listOf(SetupButton("cancel", stringResource(R.string.cancel)) { setup.back() }),
        )
        ServerView.FOUND -> foundPage(setup, label, locale)
        ServerView.NAME -> SetupPage(
            id = "name", label = label, step = 2,
            title = stringResource(R.string.server_name_title),
            fields = listOf(SetupField("name", stringResource(R.string.tv_list_name), setup.name) { setup.name = it }),
            buttons = listOf(SetupButton("done", stringResource(R.string.setup_done), main = true) { setup.back() }),
        )
    }
}

@Composable
private fun fieldsPage(setup: ServerSetup, label: String): SetupPage {
    val draft = setup.draft
    val plex = draft.brand == ServerBrand.PLEX
    val problem = setup.problem
    val parts = serverParts(draft.brand)
    val names = parts.map { partName(it, draft.brand) }
    val missing = setup.missing
    val (title, about) = when {
        missing.isNotEmpty() -> stringResource(R.string.setup_missing) to
            stringResource(R.string.setup_missing_about, missing.joinToString(", ") { names[parts.indexOf(it)] })
        problem != null -> problemText(problem, draft.brand)
        plex -> stringResource(R.string.setup_more_options) to stringResource(R.string.server_fields_plex)
        else -> stringResource(R.string.server_fields_title, draft.brand.label) to stringResource(
            if (draft.brand == ServerBrand.SILO) R.string.server_fields_silo else R.string.server_fields_about
        )
    }
    val failed = problem != null && missing.isEmpty()
    val signIn = (problem as? ServerProblem.SignIn)?.problem
    return SetupPage(
        id = "fields-${draft.brand}-$problem-${missing.firstOrNull()}",
        label = label, step = 1,
        mood = if (failed || missing.isNotEmpty()) SetupMood.PROBLEM else SetupMood.NONE,
        title = title,
        about = about,
        fields = parts.mapIndexed { index, part ->
            SetupField(
                id = part.name,
                label = names[index],
                value = draft.part(part),
                hint = if (part != ServerPart.ADDRESS) "" else when (draft.brand) {
                    ServerBrand.PLEX -> "http://192.168.1.20:32400"
                    ServerBrand.JELLYFIN, ServerBrand.EMBY -> "http://192.168.1.20:8096"
                    ServerBrand.SILO -> "https://silo.example.com"
                },
                kind = if (part == ServerPart.ADDRESS) SetupTextKind.ADDRESS else SetupTextKind.TEXT,
                // After a refused login the mistake has to be visible.
                hidden = (part == ServerPart.PASSWORD || part == ServerPart.PIN) && signIn != HomeServerSignInProblem.LOGIN_REFUSED,
                good = part == ServerPart.ADDRESS && signIn in ANSWERED && !plex,
            ) { setup.type(part, it) }
        },
        buttons = listOfNotNull(
            SetupButton(
                "check",
                stringResource(
                    when {
                        plex && draft.password.isBlank() -> R.string.server_use_code
                        failed -> R.string.setup_try_again
                        setup.isChange -> R.string.setup_check_save
                        else -> R.string.setup_check_add
                    }
                ),
                main = true,
            ) { setup.check() },
            if (draft.brand == ServerBrand.JELLYFIN) SetupButton("code", stringResource(R.string.server_quick_connect)) { setup.signInWithCode() } else null,
        ),
        note = if (failed) "" else stringResource(R.string.settings_home_server_https_note),
        firstFocus = when {
            missing.isNotEmpty() -> missing.first().name
            plex && failed -> "check"
            signIn == HomeServerSignInProblem.LOGIN_REFUSED || problem == ServerProblem.NoCodes -> ServerPart.PASSWORD.name
            signIn == HomeServerSignInProblem.PROFILE -> ServerPart.PROFILE.name
            signIn == HomeServerSignInProblem.PIN -> ServerPart.PIN.name
            failed -> ServerPart.ADDRESS.name
            else -> parts.first { draft.part(it).isBlank() || it == ServerPart.PASSWORD }.name
        },
    )
}

/** The server was there; what is wrong is in the login. */
private val ANSWERED = setOf(HomeServerSignInProblem.LOGIN_REFUSED, HomeServerSignInProblem.PROFILE, HomeServerSignInProblem.PIN)

@Composable
private fun partName(part: ServerPart, brand: ServerBrand): String = stringResource(
    when (part) {
        ServerPart.ADDRESS -> if (brand == ServerBrand.PLEX) R.string.server_address_optional else R.string.server_address
        ServerPart.USER -> R.string.settings_label_username
        ServerPart.PASSWORD -> if (brand == ServerBrand.PLEX) R.string.server_token else R.string.settings_label_password
        ServerPart.PROFILE -> R.string.server_profile
        ServerPart.PIN -> R.string.server_pin
    }
)

@Composable
private fun problemText(problem: ServerProblem, brand: ServerBrand): Pair<String, String> = when (problem) {
    ServerProblem.NoCodes -> stringResource(R.string.server_no_codes) to stringResource(R.string.server_no_codes_about)
    ServerProblem.CodeExpired -> stringResource(R.string.server_code_expired) to stringResource(R.string.server_code_expired_about)
    is ServerProblem.Other -> stringResource(R.string.server_failed) to problem.message
    is ServerProblem.SignIn -> when (problem.problem) {
        HomeServerSignInProblem.LOGIN_REFUSED ->
            stringResource(R.string.setup_login_refused) to stringResource(
                if (brand == ServerBrand.PLEX) R.string.server_plex_refused_about else R.string.setup_login_refused_about
            )
        HomeServerSignInProblem.NO_ANSWER -> stringResource(R.string.setup_no_answer) to stringResource(R.string.server_no_answer_about)
        HomeServerSignInProblem.NOT_A_SERVER ->
            stringResource(R.string.server_not_found, brand.label) to stringResource(
                if (brand == ServerBrand.SILO) R.string.server_not_found_silo else R.string.server_not_found_about
            )
        HomeServerSignInProblem.NOT_ALLOWED -> stringResource(R.string.server_not_allowed) to stringResource(R.string.server_not_allowed_about)
        HomeServerSignInProblem.PROFILE -> stringResource(R.string.server_which_profile) to stringResource(R.string.server_which_profile_about)
        HomeServerSignInProblem.PIN -> stringResource(R.string.server_needs_pin) to stringResource(R.string.server_needs_pin_about)
        HomeServerSignInProblem.IS_PLEX -> stringResource(R.string.server_is_plex) to stringResource(R.string.server_is_plex_about)
        HomeServerSignInProblem.NOTHING_SHARED -> stringResource(R.string.server_nothing_shared) to stringResource(R.string.server_nothing_shared_about)
    }
}

@Composable
private fun codePage(setup: ServerSetup, label: String, onOpenSignIn: ((String) -> Unit)?): SetupPage {
    val plex = setup.draft.brand == ServerBrand.PLEX
    val session = setup.code ?: return SetupPage(
        id = "code-asked", label = label, step = 1, mood = SetupMood.BUSY,
        title = stringResource(R.string.server_code_asking),
        buttons = listOf(SetupButton("cancel", stringResource(R.string.cancel)) { setup.back() }),
    )
    // Plex hands out a long code that travels in the address; only a short one is for typing.
    val typed = session.code.length <= CODE_FOR_TYPING
    return SetupPage(
        id = "code", label = label, step = 1,
        title = stringResource(if (plex) R.string.server_code_plex else R.string.server_code_jellyfin),
        about = stringResource(
            when {
                !plex -> R.string.server_code_jellyfin_about
                onOpenSignIn != null -> R.string.server_code_plex_touch
                else -> R.string.server_code_plex_about
            }
        ),
        facts = if (typed) listOf(SetupFact(session.code, stringResource(R.string.settings_code))) else emptyList(),
        waiting = stringResource(R.string.server_code_waiting),
        code = if (onOpenSignIn == null) session.verificationUrl else "",
        buttons = listOfNotNull(
            onOpenSignIn?.let { open ->
                SetupButton("open", stringResource(R.string.server_code_open, setup.draft.brand.label), main = true) { open(session.verificationUrl) }
            },
            if (plex) SetupButton("fields", stringResource(R.string.setup_more_options)) { setup.openFields() } else null,
            SetupButton("cancel", stringResource(R.string.cancel)) { setup.back() },
        ),
        firstFocus = "cancel",
    )
}

private const val CODE_FOR_TYPING = 8

/** What answered, which can be another server than the one that was picked. */
private fun foundBrand(picked: ServerBrand, kind: HomeServerKind): ServerBrand = when (kind) {
    HomeServerKind.PLEX -> ServerBrand.PLEX
    HomeServerKind.EMBY -> ServerBrand.EMBY
    HomeServerKind.JELLYFIN -> if (picked == ServerBrand.SILO) picked else ServerBrand.JELLYFIN
    HomeServerKind.UNKNOWN -> picked
}

@Composable
private fun foundPage(setup: ServerSetup, label: String, locale: Locale): SetupPage {
    val connection = setup.connected ?: return SetupPage("found", label, 2, "")
    val libraries = connection.collections.count { it.enabled }
    return SetupPage(
        id = "found", label = label, step = 2, mood = SetupMood.GOOD,
        title = stringResource(R.string.server_works),
        about = stringResource(R.string.server_works_about),
        facts = listOfNotNull(
            SetupFact(foundBrand(setup.draft.brand, connection.serverKind).label, connection.serverUrl.substringAfter("://")),
            connection.userName.takeIf { it.isNotBlank() }?.let { SetupFact(it, stringResource(R.string.server_fact_account)) },
            if (libraries > 0) SetupFact(NumberFormat.getIntegerInstance(locale).format(libraries), stringResource(R.string.server_fact_libraries)) else null,
        ),
        rows = listOf(SetupRow.Choice("name", stringResource(R.string.tv_list_name), setup.name) { setup.openName() }),
        buttons = listOf(SetupButton("done", stringResource(R.string.setup_done), main = true) { setup.finish() }),
        firstFocus = "done",
    )
}
