package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.IptvSourceContents
import com.arflix.tv.data.repository.IptvSourceDraft
import com.arflix.tv.data.repository.IptvSourceTestResult
import com.arflix.tv.data.repository.ProviderMessage
import com.arflix.tv.data.repository.TvListKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Everything the TV list form holds. [address] is the server, the link or the portal, by [kind]. */
internal data class TvListDraft(
    val kind: TvListKind = TvListKind.LOGIN,
    val address: String = "",
    val user: String = "",
    val password: String = "",
    val mac: String = "",
    val guide: String = "",
    /** One per line. */
    val backups: String = "",
    val name: String = "",
    val liveTv: Boolean = true,
    val films: Boolean = true,
    val series: Boolean = true,
    val streams: IptvConnectionLimit = IptvConnectionLimit.AUTO,
) {
    /** The parts that are needed and still empty. */
    val missing: List<TvListPart>
        get() = tvListParts(kind).filter { part(it).isBlank() }

    fun part(part: TvListPart): String = when (part) {
        TvListPart.ADDRESS -> address
        TvListPart.USER -> user
        TvListPart.PASSWORD -> password
        TvListPart.MAC -> mac
    }

    /** [text] typed or pasted into [part]. A whole message or a link with the login in it fills the other parts too. */
    fun typed(part: TvListPart, text: String): TvListDraft {
        val pasted = text.length - part(part).length >= PASTED_AT_ONCE
        if (pasted && part == TvListPart.ADDRESS && kind != TvListKind.LINK) {
            val message = ProviderMessage.read(text)
            if (message.kind == kind && message.address.isNotEmpty()) return filledWith(message)
        }
        return when (part) {
            TvListPart.ADDRESS -> copy(address = text)
            TvListPart.USER -> copy(user = text)
            TvListPart.PASSWORD -> copy(password = text)
            TvListPart.MAC -> copy(mac = text)
        }
    }

    fun filledWith(message: ProviderMessage): TvListDraft = copy(
        kind = message.kind ?: kind,
        address = message.address,
        user = message.user,
        password = message.password,
        mac = message.mac,
        // The provider's own guide is found by itself for a login.
        guide = if (message.kind == TvListKind.LINK && message.guide.isNotEmpty()) message.guide else guide,
    )

    fun source(): IptvSourceDraft = when (kind) {
        TvListKind.LOGIN -> IptvSourceDraft.playlist(server, user, password, backups)
        TvListKind.LINK -> IptvSourceDraft.playlist(address, "", "", backups)
        TvListKind.PORTAL -> IptvSourceDraft.portal(address, mac, backups)
    }

    /** The server without a file behind it, as the address of a login. */
    val server: String get() = ProviderMessage.serverOf(address)

    /** The site the list comes from. */
    val host: String
        get() = address.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@').substringBefore(':')

    private companion object {
        const val PASTED_AT_ONCE = 8
    }
}

internal enum class TvListPart { ADDRESS, USER, PASSWORD, MAC }

internal fun tvListParts(kind: TvListKind): List<TvListPart> = when (kind) {
    TvListKind.LOGIN -> listOf(TvListPart.ADDRESS, TvListPart.USER, TvListPart.PASSWORD)
    TvListKind.LINK -> listOf(TvListPart.ADDRESS)
    TvListKind.PORTAL -> listOf(TvListPart.ADDRESS, TvListPart.MAC)
}

/** A name for a list nobody named: its site, with a number when that is taken. */
internal fun tvListName(host: String, used: Collection<String>): String {
    val base = host.removePrefix("www.").ifBlank { return "" }
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) base else "$base $it" }
        .first { name -> used.none { it.equals(name, ignoreCase = true) } }
}

internal enum class TvListView { KIND, PASTE, FIELDS, MORE, CHECKING, FOUND, NAME }

/** Where adding or changing a TV list stands. */
@Stable
internal class TvListSetup(
    start: TvListDraft?,
    private val scope: CoroutineScope,
    private val usedNames: Collection<String>,
    private val test: suspend (IptvSourceDraft) -> IptvSourceTestResult,
    /** Saves the list, under its own id the second time. */
    private val save: (TvListDraft) -> Unit,
    private val close: () -> Unit,
) {
    val isChange = start != null
    var view by mutableStateOf(if (isChange) TvListView.FIELDS else TvListView.KIND)
        private set
    var draft by mutableStateOf(start ?: TvListDraft())
        private set

    /** Why the last check failed; the fields say it until something is typed. */
    var problem by mutableStateOf<IptvSourceTestResult?>(null)
        private set
    var showsMissing by mutableStateOf(false)
        private set
    var contents by mutableStateOf<IptvSourceContents?>(null)
        private set
    var message by mutableStateOf("")
    var messageUnreadable by mutableStateOf(false)
        private set
    private var saved: TvListDraft? = null
    private var job: Job? = null

    fun choose(kind: TvListKind) {
        if (kind != draft.kind) draft = TvListDraft(kind = kind)
        problem = null
        showsMissing = false
        view = TvListView.FIELDS
    }

    fun type(part: TvListPart, text: String) {
        if (text == draft.part(part)) return
        draft = draft.typed(part, text)
        showsMissing = false
    }

    fun change(changed: TvListDraft) {
        draft = changed
    }

    /** Uses [text] when it holds a list; false when it does not. */
    fun useMessage(text: String): Boolean {
        val read = ProviderMessage.read(text)
        if (read.kind == null || read.address.isEmpty() || (isChange && read.kind != draft.kind)) return false
        draft = draft.filledWith(read)
        problem = null
        showsMissing = false
        view = TvListView.FIELDS
        return true
    }

    /** What is on the clipboard, or a page to paste it when that holds nothing to use. */
    fun pasteMessage(clipboard: String) {
        messageUnreadable = false
        if (!useMessage(clipboard)) view = TvListView.PASTE
    }

    fun readMessage() {
        messageUnreadable = !useMessage(message)
    }

    fun openMore() {
        view = TvListView.MORE
    }

    fun openName() {
        view = TvListView.NAME
    }

    fun check() {
        if (draft.missing.isNotEmpty()) {
            showsMissing = true
            problem = null
            return
        }
        view = TvListView.CHECKING
        val checked = draft
        job = scope.launch {
            val result = test(checked.source())
            if (result is IptvSourceTestResult.Works) {
                contents = result.contents
                problem = null
                keep()
                view = TvListView.FOUND
            } else {
                problem = result
                view = TvListView.FIELDS
            }
        }
    }

    fun addAnyway() {
        keep()
        close()
    }

    /** Leaves the last page, with what was changed there. */
    fun finish(then: () -> Unit = {}) {
        if (saved != draft) keep()
        close()
        then()
    }

    fun back() {
        when (view) {
            TvListView.KIND -> close()
            TvListView.PASTE -> view = TvListView.KIND
            TvListView.FIELDS -> if (isChange) close() else view = TvListView.KIND
            TvListView.MORE -> view = TvListView.FIELDS
            TvListView.CHECKING -> {
                job?.cancel()
                view = TvListView.FIELDS
            }
            TvListView.FOUND -> finish()
            TvListView.NAME -> view = TvListView.FOUND
        }
    }

    // Saved as soon as it works, so it is not lost when someone leaves the app on the last page.
    private fun keep() {
        if (draft.name.isBlank()) draft = draft.copy(name = tvListName(draft.host, usedNames))
        saved = draft
        save(draft)
    }
}
