package com.arflix.tv.ui.screens.player.subtitles.ai

import com.arflix.tv.ui.screens.player.subtitles.CLAUDE_ERROR_MAX_TOKENS
import com.arflix.tv.ui.screens.player.subtitles.TRANSLATION_ERROR_CONTENT_BLOCKED
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CustomAiProviderTest {

    private val chat = CustomAiConfig(
        enabled = true,
        protocol = AiProtocol.OPENAI_CHAT,
        baseUrl = "https://api.deepseek.com/v1/",
        apiKey = "sk-x",
        model = "deepseek-chat",
    )

    @Test fun `presets contain only the three default protocols`() {
        assertEquals(3, AiPresets.all.size)
        assertEquals(
            listOf(AiProtocol.OPENAI_CHAT, AiProtocol.OPENAI_RESPONSES, AiProtocol.ANTHROPIC),
            AiPresets.all.map { it.protocol }
        )
    }

    @Test fun `endpoint is appended to a base url and kept when already complete`() {
        assertEquals("https://api.deepseek.com/v1/chat/completions", chat.endpointUrl())
        assertEquals("https://api.openai.com/v1/responses",
            CustomAiConfig.resolveEndpoint("https://api.openai.com/v1", AiProtocol.OPENAI_RESPONSES))
        assertEquals("https://api.anthropic.com/v1/messages",
            CustomAiConfig.resolveEndpoint("https://api.anthropic.com/v1", AiProtocol.ANTHROPIC))
        assertEquals("https://x.example/openai/chat/completions",
            CustomAiConfig.resolveEndpoint("https://x.example/openai/chat/completions", AiProtocol.ANTHROPIC))
    }

    @Test fun `completeness - key optional only for local servers`() {
        assertTrue(chat.isActive)
        assertFalse(chat.copy(apiKey = "").isComplete)
        assertTrue(chat.copy(apiKey = "", baseUrl = "http://192.168.1.5:11434/v1").isComplete)
        assertFalse(chat.copy(model = "").isComplete)
        assertFalse(chat.copy(enabled = false).isActive)
    }

    @Test fun `request bodies per protocol`() {
        val c = CustomAiWire.buildBody(chat, "SYS", "USER", true)
        assertEquals("deepseek-chat", c.getString("model"))
        assertEquals("system", c.getJSONArray("messages").getJSONObject(0).getString("role"))
        assertEquals("USER", c.getJSONArray("messages").getJSONObject(1).getString("content"))

        val r = CustomAiWire.buildBody(chat.copy(protocol = AiProtocol.OPENAI_RESPONSES), "SYS", "USER", true)
        assertEquals("SYS", r.getString("instructions"))
        assertEquals("USER", r.getString("input"))

        val a = CustomAiWire.buildBody(chat.copy(protocol = AiProtocol.ANTHROPIC, temperature = ""), "SYS", "USER", true)
        assertEquals("SYS", a.getString("system"))
        assertTrue(a.getInt("max_tokens") > 0)
        assertFalse(a.has("temperature"))
    }

    @Test fun `auth headers per protocol, extra headers override`() {
        assertTrue(CustomAiWire.headers(chat).contains("Authorization" to "Bearer sk-x"))
        val anth = CustomAiWire.headers(chat.copy(protocol = AiProtocol.ANTHROPIC, extraHeaders = "anthropic-version: 2024-01-01\nX-Test: 1"))
        assertTrue(anth.contains("x-api-key" to "sk-x"))
        assertTrue(anth.contains("anthropic-version" to "2024-01-01"))
        assertEquals(1, anth.count { it.first.equals("anthropic-version", true) })
        assertTrue(anth.contains("X-Test" to "1"))
    }

    @Test fun `response text extraction for the three APIs`() {
        assertEquals("[\"0: 你好\"]", CustomAiWire.extractText(AiProtocol.OPENAI_CHAT,
            """{"choices":[{"message":{"role":"assistant","content":"<think>x</think>[\"0: 你好\"]"}}]}"""))
        assertEquals("ok", CustomAiWire.extractText(AiProtocol.OPENAI_RESPONSES, """{"output_text":"ok"}"""))
        assertEquals("ok2", CustomAiWire.extractText(AiProtocol.OPENAI_RESPONSES,
            """{"output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":"ok2"}]}]}"""))
        assertEquals("hi", CustomAiWire.extractText(AiProtocol.ANTHROPIC,
            """{"content":[{"type":"thinking","thinking":"..."},{"type":"text","text":"hi"}]}"""))
        assertNull(CustomAiWire.extractText(AiProtocol.ANTHROPIC, """{"content":[]}"""))
    }

    @Test fun `config round-trips including 256k max tokens and thinking effort`() {
        val c = chat.copy(
            temperature = "",
            extraHeaders = "A: b",
            maxTokens = CustomAiConfig.MAX_OUTPUT_TOKENS,
            protocol = AiProtocol.ANTHROPIC,
            thinkingEffort = ThinkingEffort.HIGH,
        )
        assertEquals(c, CustomAiConfigStore.decode(CustomAiConfigStore.encode(c)))
        assertEquals(CustomAiConfig.MAX_OUTPUT_TOKENS, CustomAiWire.buildBody(c, "S", "U", true).getInt("max_tokens"))
        assertEquals(CustomAiConfig(), CustomAiConfigStore.decode("not json"))

        // Out-of-range maxTokens clamp to 256..262144.
        val clampedHigh = CustomAiConfigStore.decode("""{"maxTokens": 300000}""")
        assertEquals(CustomAiConfig.MAX_OUTPUT_TOKENS, clampedHigh.maxTokens)
        val clampedLow = CustomAiConfigStore.decode("""{"maxTokens": 100}""")
        assertEquals(CustomAiConfig.MIN_MAX_TOKENS, clampedLow.maxTokens)

        // Legacy boolean disableThinking migration.
        assertEquals(ThinkingEffort.OFF, CustomAiConfigStore.decode("""{"disableThinking": true}""").thinkingEffort)
        assertEquals(ThinkingEffort.DEFAULT, CustomAiConfigStore.decode("""{"disableThinking": false}""").thinkingEffort)
    }

    @Test fun `thinking effort levels serialize cleanly across all three protocols`() {
        val ds = CustomAiWire.buildBody(chat, "S", "U", true)
        assertEquals("disabled", ds.getJSONObject("thinking").getString("type"))
        assertFalse(CustomAiWire.buildBody(chat.copy(thinkingEffort = ThinkingEffort.DEFAULT), "S", "U", true).has("thinking"))
        assertFalse(CustomAiWire.buildBody(chat, "S", "U", true, withThinkingControl = false).has("thinking"))

        val qwen = CustomAiWire.buildBody(chat.copy(baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1", model = "qwen-plus"), "S", "U", true)
        assertEquals(false, qwen.getBoolean("enable_thinking"))
        assertEquals(true, CustomAiWire.buildBody(chat.copy(baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1", model = "qwen-plus", thinkingEffort = ThinkingEffort.MEDIUM), "S", "U", true).getBoolean("enable_thinking"))

        val gpt5 = CustomAiWire.buildBody(chat.copy(baseUrl = "https://api.openai.com/v1", model = "gpt-5-mini"), "S", "U", true)
        assertEquals("minimal", gpt5.getString("reasoning_effort"))
        val gpt41 = CustomAiWire.buildBody(chat.copy(baseUrl = "https://api.openai.com/v1", model = "gpt-4.1-mini"), "S", "U", true)
        assertFalse(gpt41.has("reasoning_effort"))

        // Custom relay with effort levels sends reasoning_effort for OpenAI Chat and reasoning.effort for Responses.
        val proxyLow = CustomAiWire.buildBody(chat.copy(baseUrl = "https://my.proxy/v1", model = "gpt-5.4", thinkingEffort = ThinkingEffort.LOW), "S", "U", true)
        assertEquals("low", proxyLow.getString("reasoning_effort"))
        val proxyOff = CustomAiWire.buildBody(chat.copy(baseUrl = "https://my.proxy/v1", model = "llama", thinkingEffort = ThinkingEffort.OFF), "S", "U", true)
        assertFalse(proxyOff.has("thinking") || proxyOff.has("reasoning_effort") || proxyOff.has("enable_thinking"))

        // OpenAI Responses & OpenRouter support LOW/MEDIUM/HIGH/XHIGH/MAX effort levels.
        val respHigh = CustomAiWire.buildBody(chat.copy(protocol = AiProtocol.OPENAI_RESPONSES, baseUrl = "https://api.openai.com/v1", model = "gpt-5.4", thinkingEffort = ThinkingEffort.HIGH), "S", "U", true)
        assertEquals("high", respHigh.getJSONObject("reasoning").getString("effort"))
        val respMax = CustomAiWire.buildBody(chat.copy(protocol = AiProtocol.OPENAI_RESPONSES, baseUrl = "https://api.openai.com/v1", model = "gpt-5.4", thinkingEffort = ThinkingEffort.MAX), "S", "U", true)
        assertEquals("max", respMax.getJSONObject("reasoning").getString("effort"))
        val chatXHigh = CustomAiWire.buildBody(chat.copy(baseUrl = "https://api.openai.com/v1", model = "gpt-5.4", thinkingEffort = ThinkingEffort.XHIGH), "S", "U", true)
        assertEquals("xhigh", chatXHigh.getString("reasoning_effort"))
        val orMax = CustomAiWire.buildBody(chat.copy(baseUrl = "https://openrouter.ai/api/v1", model = "anthropic/claude-sonnet-4", thinkingEffort = ThinkingEffort.MAX), "S", "U", true)
        assertEquals("max", orMax.getJSONObject("reasoning").getString("effort"))
        val respOff = CustomAiWire.buildBody(chat.copy(protocol = AiProtocol.OPENAI_RESPONSES, baseUrl = "https://api.openai.com/v1", model = "o4-mini"), "S", "U", true)
        assertEquals("low", respOff.getJSONObject("reasoning").getString("effort"))

        // Anthropic Messages: OFF disables thinking; LOW..MAX enable budget_tokens, omit temperature, and ensure max_tokens > budget_tokens.
        val anthOff = CustomAiWire.buildBody(chat.copy(protocol = AiProtocol.ANTHROPIC), "S", "U", true)
        assertEquals("disabled", anthOff.getJSONObject("thinking").getString("type"))
        val anthMed = CustomAiWire.buildBody(
            chat.copy(protocol = AiProtocol.ANTHROPIC, temperature = "0.2", maxTokens = 2048, thinkingEffort = ThinkingEffort.MEDIUM),
            "S", "U", true
        )
        assertEquals("enabled", anthMed.getJSONObject("thinking").getString("type"))
        val budget = anthMed.getJSONObject("thinking").getInt("budget_tokens")
        assertEquals(4096, budget)
        assertTrue(anthMed.getInt("max_tokens") > budget)
        assertFalse(anthMed.has("temperature"))

        val anthXHigh = CustomAiWire.buildBody(
            chat.copy(protocol = AiProtocol.ANTHROPIC, temperature = "0.2", maxTokens = 4096, thinkingEffort = ThinkingEffort.XHIGH),
            "S", "U", true
        )
        assertEquals(24576, anthXHigh.getJSONObject("thinking").getInt("budget_tokens"))
        assertTrue(anthXHigh.getInt("max_tokens") > 24576)
        assertFalse(anthXHigh.has("temperature"))

        val anthMax = CustomAiWire.buildBody(
            chat.copy(protocol = AiProtocol.ANTHROPIC, temperature = "0.2", maxTokens = 4096, thinkingEffort = ThinkingEffort.MAX),
            "S", "U", true
        )
        assertEquals(65536, anthMax.getJSONObject("thinking").getInt("budget_tokens"))
        assertTrue(anthMax.getInt("max_tokens") > 65536)
        assertFalse(anthMax.has("temperature"))
        assertEquals(ThinkingEffort.XHIGH, CustomAiConfigStore.decode(CustomAiConfigStore.encode(chat.copy(thinkingEffort = ThinkingEffort.XHIGH))).thinkingEffort)
        assertEquals(ThinkingEffort.MAX, CustomAiConfigStore.decode(CustomAiConfigStore.encode(chat.copy(thinkingEffort = ThinkingEffort.MAX))).thinkingEffort)
    }

    @Test fun `extra body json is merged and invalid json ignored`() {
        val b = CustomAiWire.buildBody(chat.copy(extraBody = "{\"top_p\":0.5,\"thinking\":{\"type\":\"enabled\"}}"), "S", "U", true)
        assertEquals(0.5, b.getDouble("top_p"), 1e-9)
        assertEquals("enabled", b.getJSONObject("thinking").getString("type"))
        assertFalse(CustomAiWire.buildBody(chat.copy(extraBody = "{oops"), "S", "U", true).has("oops"))
    }

    @Test fun `provider stop reasons map to the batch retry markers`() {
        assertEquals(TRANSLATION_ERROR_CONTENT_BLOCKED, CustomAiWire.incompleteReason(
            AiProtocol.OPENAI_CHAT, """{"choices":[{"finish_reason":"content_filter"}]}""",
        ))
        assertEquals(CLAUDE_ERROR_MAX_TOKENS, CustomAiWire.incompleteReason(
            AiProtocol.OPENAI_RESPONSES, """{"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"}}""",
        ))
        assertEquals(TRANSLATION_ERROR_CONTENT_BLOCKED, CustomAiWire.incompleteReason(
            AiProtocol.OPENAI_RESPONSES, """{"status":"incomplete","incomplete_details":{"reason":"content_filter"}}""",
        ))
        assertEquals(CLAUDE_ERROR_MAX_TOKENS, CustomAiWire.incompleteReason(
            AiProtocol.ANTHROPIC, """{"stop_reason":"max_tokens"}""",
        ))
        assertEquals(TRANSLATION_ERROR_CONTENT_BLOCKED, CustomAiWire.incompleteReason(
            AiProtocol.ANTHROPIC, """{"stop_reason":"refusal"}""",
        ))
        assertNull(CustomAiWire.incompleteReason(
            AiProtocol.OPENAI_CHAT, """{"choices":[{"finish_reason":"stop","message":{"refusal":null}}]}""",
        ))
    }

    @Test fun `several services round-trip and can be reordered preserving activeId`() {
        val a = chat.copy(id = "a", name = "DeepSeek", enabled = false)
        val b = chat.copy(id = "b", name = "Claude", protocol = AiProtocol.ANTHROPIC, enabled = false)
        val c = chat.copy(id = "c", name = "OpenAI", protocol = AiProtocol.OPENAI_RESPONSES, enabled = false)
        val p = CustomAiProfiles(listOf(a, b, c), activeId = "b")
        val back = CustomAiConfigStore.decodeProfiles(CustomAiConfigStore.encodeProfiles(p))
        assertEquals(listOf(a, b, c), back.profiles)
        assertEquals("b", back.activeId)
        assertTrue(back.active.isActive)
        assertEquals("Claude", back.active.name)
        assertFalse(CustomAiProfiles(listOf(a), null).active.isActive)
        assertNull(CustomAiConfigStore.decodeProfiles("""{"activeId":"zzz","profiles":[]}""").activeId)

        val reordered = CustomAiConfigStore.reorderProfiles(listOf(a, b, c), listOf("c", "unknown", "a", "a"))
        assertEquals(listOf(c, a, b), reordered)
    }

    @Test fun `thinking effort enum tolerates legacy JSONObject check`() {
        val legacy = JSONObject("""{"model":"gpt-4.1-mini","disableThinking":false}""")
        assertEquals(ThinkingEffort.DEFAULT, CustomAiConfigStore.decodeJson(legacy).thinkingEffort)
    }
}
