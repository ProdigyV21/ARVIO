package com.arflix.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.data.assistant.ArvioAssistant
import com.arflix.tv.data.assistant.AssistantError
import com.arflix.tv.data.assistant.AssistantProposal
import com.arflix.tv.data.assistant.AssistantResult
import com.arflix.tv.data.assistant.AssistantUndo
import com.arflix.tv.data.assistant.AssistantUsage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
) {
    /** The answer the Add/Apply and Undo buttons are for; an older one is history. */
    val current: AssistantExchange? get() = exchanges.lastOrNull { it.proposal != null }
}

@HiltViewModel
class AssistantViewModel @Inject constructor(private val assistant: ArvioAssistant) : ViewModel() {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    /** Asks what this person can use, so it is right just after buying Premium or saving a key. */
    fun refresh() = work { checkAccess() }

    private suspend fun checkAccess() = when (val result = assistant.usage()) {
        is AssistantResult.Failed -> _state.update { it.copy(blocked = result.error) }
        is AssistantResult.Ok -> _state.update { it.copy(usage = result.usage, blocked = null) }
    }

    fun ask(text: String) {
        val message = text.trim().take(ArvioAssistant.MAX_MESSAGE_CHARS)
        if (message.isEmpty()) return
        work(failed = { updateLast { it.copy(error = AssistantError.FAILED) } }) {
            val earlier = _state.value.exchanges.mapNotNull { it.proposal }
            // A question that failed makes way for the next one.
            _state.update { state -> state.copy(exchanges = state.exchanges.filter { it.error == null } + AssistantExchange(message)) }
            when (val result = assistant.ask(message, earlier)) {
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
    }

    fun apply() {
        val exchange = _state.value.current?.takeIf { it.step != AssistantExchange.Step.APPLIED } ?: return
        val proposal = exchange.proposal ?: return
        work(failed = { replace(exchange) { it.copy(error = AssistantError.FAILED) } }) {
            val undo = assistant.apply(proposal)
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
