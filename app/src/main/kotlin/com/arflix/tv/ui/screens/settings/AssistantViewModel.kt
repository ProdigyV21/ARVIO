package com.arflix.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.assistant.ArvioAssistant
import com.arflix.tv.data.assistant.AssistantCatalog
import com.arflix.tv.data.assistant.AssistantError
import com.arflix.tv.data.assistant.AssistantHistory
import com.arflix.tv.data.assistant.AssistantProgramme
import com.arflix.tv.data.assistant.AssistantProposal
import com.arflix.tv.data.assistant.AssistantResult
import com.arflix.tv.data.assistant.AssistantSettingsSource
import com.arflix.tv.data.assistant.AssistantUndo
import com.arflix.tv.data.assistant.AssistantUsage
import com.arflix.tv.data.repository.SportsPreferencesRepository
import com.arflix.tv.data.repository.SportsSwitchRequest
import com.arflix.tv.ui.screens.tv.live.programmeReminder
import com.arflix.tv.ui.screens.tv.live.programmeReminderId
import com.arflix.tv.ui.screens.tv.live.remindedProgrammeIds
import com.arflix.tv.ui.screens.tv.live.withProgrammeReminder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One question and what came of it. */
data class AssistantExchange(
    val message: String,
    val proposal: AssistantProposal? = null,
    val error: AssistantError? = null,
    val step: Step = Step.PROPOSED,
    val undo: AssistantUndo? = null,
) {
    enum class Step { PROPOSED, APPLIED, UNDONE }
}

data class AssistantUiState(
    val exchanges: List<AssistantExchange> = emptyList(),
    /** Asking, or making a change: one thing at a time. */
    val working: Boolean = false,
    val usage: AssistantUsage? = null,
    /** Why the assistant can't be asked anything at all. */
    val blocked: AssistantError? = null,
    /** This profile lets the assistant know what it watched and saved. */
    val sharesHistory: Boolean = false,
) {
    /** The answer the Add/Apply and Undo buttons are for; an older one is history. */
    val current: AssistantExchange? get() = exchanges.lastOrNull { it.proposal != null }
}

/** The reminder ids of every channel that shows this programme; the guide may have set one on another copy. */
internal fun AssistantProgramme.reminderIds(): Set<String> = channelIds.map { programmeReminderId(it, program) }.toSet()

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val assistant: ArvioAssistant,
    private val history: AssistantHistory,
    private val sportsPreferences: SportsPreferencesRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AssistantUiState(sharesHistory = history.isShared))
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    /** Asks what this person can use, so it is right just after buying Premium or saving a key. */
    fun refresh() = work { checkAccess() }

    private var started = false

    /** Once per visit: checks access and asks [question], if this screen was opened with one. */
    fun start(question: String?, settings: AssistantSettingsSource) {
        if (started) return
        started = true
        val message = question?.trim()?.take(ArvioAssistant.MAX_MESSAGE_CHARS).orEmpty()
        work(failed = { updateLast { it.copy(error = AssistantError.FAILED) } }) {
            checkAccess()
            if (message.isNotEmpty() && _state.value.blocked == null) answer(message, settings)
        }
    }

    private suspend fun checkAccess() = when (val result = assistant.usage()) {
        is AssistantResult.Failed -> _state.update { it.copy(blocked = result.error) }
        is AssistantResult.Ok -> _state.update { it.copy(usage = result.usage, blocked = null) }
    }

    fun setSharesHistory(on: Boolean) {
        history.setShared(on)
        _state.update { it.copy(sharesHistory = on) }
    }

    /** Programmes with a reminder; the TV guide shows and sets the same ones. */
    val remindedIds: StateFlow<Set<String>> = sportsPreferences.reminders.map { it.remindedProgrammeIds() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleReminder(programme: AssistantProgramme) {
        val reminder = programmeReminder(programme.channelIds, programme.program) ?: return
        val copies = programme.reminderIds()
        val on = remindedIds.value.none { it in copies }
        viewModelScope.launch {
            sportsPreferences.updateReminders { list -> list.filterNot { it.eventId in copies }.withProgrammeReminder(reminder, on) }
        }
    }

    /** Asks Live TV to play the programme's channel; the caller then opens Live TV. */
    fun watch(programme: AssistantProgramme) {
        val id = programmeReminderId(programme.channelIds.first(), programme.program)
        sportsPreferences.requestSwitch(SportsSwitchRequest(id, programme.program.title, programme.channelIds))
    }

    fun ask(text: String, settings: AssistantSettingsSource) {
        val message = text.trim().take(ArvioAssistant.MAX_MESSAGE_CHARS)
        if (message.isEmpty()) return
        work(failed = { updateLast { it.copy(error = AssistantError.FAILED) } }) { answer(message, settings) }
    }

    private suspend fun answer(message: String, settings: AssistantSettingsSource) {
        val earlier = _state.value.exchanges.mapNotNull { it.proposal }
        // A question that failed makes way for the next one.
        _state.update { state -> state.copy(exchanges = state.exchanges.filter { it.error == null } + AssistantExchange(message)) }
        when (val result = assistant.ask(message, earlier, settings.rows())) {
            is AssistantResult.Failed -> {
                updateLast { it.copy(error = result.error) }
                if (result.error in BLOCKING) _state.update { it.copy(blocked = result.error) }
            }
            is AssistantResult.Ok -> {
                updateLast { it.copy(proposal = result.value) }
                _state.update { it.copy(usage = result.usage) }
                // That was the last one this month: their own key takes over, if they have one.
                if (result.usage.limit in 1..result.usage.used) checkAccess()
            }
        }
    }

    /** Makes the proposed changes, or adds the one [suggestion] to Home as a row. */
    fun apply(settings: AssistantSettingsSource, suggestion: AssistantCatalog? = null) {
        val exchange = _state.value.current?.takeIf { it.step != AssistantExchange.Step.APPLIED } ?: return
        val proposal = exchange.proposal ?: return
        work(failed = { replace(exchange) { it.copy(error = AssistantError.FAILED) } }) {
            val undo = assistant.apply(proposal, settings, suggestion)
            replace(exchange) {
                if (undo == null) it.copy(error = AssistantError.FAILED)
                else it.copy(step = AssistantExchange.Step.APPLIED, undo = undo, error = null)
            }
        }
    }

    fun undo() {
        val exchange = _state.value.current ?: return
        val undo = exchange.undo ?: return
        work {
            assistant.undo(undo)
            replace(exchange) { it.copy(step = AssistantExchange.Step.UNDONE, undo = null) }
        }
    }

    private fun updateLast(change: (AssistantExchange) -> AssistantExchange) {
        _state.value.exchanges.lastOrNull()?.let { replace(it, change) }
    }

    private fun replace(exchange: AssistantExchange, change: (AssistantExchange) -> AssistantExchange) = _state.update { state ->
        state.copy(exchanges = state.exchanges.map { if (it === exchange) change(it) else it })
    }

    private fun work(failed: () -> Unit = {}, block: suspend () -> Unit) {
        if (_state.value.working) return
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed()
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    private companion object {
        val BLOCKING = setOf(AssistantError.SIGNED_OUT, AssistantError.NO_PREMIUM, AssistantError.MONTHLY_LIMIT, AssistantError.UNAVAILABLE)
    }
}
