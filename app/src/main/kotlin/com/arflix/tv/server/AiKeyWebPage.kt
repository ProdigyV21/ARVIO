package com.arflix.tv.server

import androidx.annotation.StringRes
import com.arflix.tv.R
import com.arflix.tv.util.uiText
import java.util.Locale

object AiKeyWebPage {

    private val RTL_LANGUAGES = setOf("ar", "he", "iw", "fa", "ur")

    /** The page follows the language of the app, which is also the default locale. */
    private val htmlAttributes: String
        get() = Locale.getDefault().let {
            "lang=\"${it.toLanguageTag()}\" dir=\"${if (it.language in RTL_LANGUAGES) "rtl" else "ltr"}\""
        }

    private fun html(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** [text] as a JavaScript string literal, quotes included. */
    private fun js(text: String): String =
        "'" + text.replace("\\", "\\\\").replace("'", "\\'").replace("<", "\\u003c").replace("\n", " ") + "'"

    private fun htmlWithLink(english: String, @StringRes id: Int, url: String, label: String): String =
        html(uiText(english, id, LINK_MARK)).replace(LINK_MARK, "<a href=\"$url\" target=\"_blank\">$label</a>")

    private const val LINK_MARK = "{link}"

    private val sharedCss = """
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@300;400;500;600;700&display=swap" rel="stylesheet">
<style>
  * { margin: 0; padding: 0; box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  *:focus, *:active { outline: none !important; }
  body {
    font-family: 'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
    background: #000; color: #fff; min-height: 100vh; line-height: 1.5;
  }
  .page { max-width: 500px; margin: 0 auto; padding: 0 1.5rem 6rem; }
  .header { text-align: center; padding: 3rem 0 2.5rem; border-bottom: 1px solid rgba(255,255,255,0.05); margin-bottom: 2.5rem; }
  .header-logo { height: 40px; width: auto; margin-bottom: 0.5rem; filter: brightness(0) invert(1); opacity: 0.9; }
  .header p { font-size: 0.875rem; font-weight: 300; color: rgba(255,255,255,0.4); }
  label { display: block; font-size: 0.75rem; font-weight: 500; color: rgba(255,255,255,0.3); letter-spacing: 0.1em; text-transform: uppercase; margin-bottom: 0.75rem; }
  input[type=text], input[type=password] {
    width: 100%; background: transparent; border: 1px solid rgba(255,255,255,0.12);
    border-radius: 100px; padding: 0.875rem 1.25rem; color: #fff;
    font-family: inherit; font-size: 0.9rem; transition: border-color 0.3s ease; margin-bottom: 0.75rem;
  }
  input:focus { border-color: rgba(255,255,255,0.4); }
  input::placeholder { color: rgba(255,255,255,0.2); }
  .show-toggle { font-size: 0.8rem; color: rgba(255,255,255,0.3); cursor: pointer; display: inline-flex; align-items: center; gap: 0.4rem; margin-bottom: 1.5rem; user-select: none; }
  .show-toggle:hover { color: rgba(255,255,255,0.6); }
  .hint { font-size: 0.8rem; color: rgba(255,255,255,0.25); margin-bottom: 2rem; line-height: 1.6; }
  .hint a { color: rgba(255,255,255,0.45); }
  .btn { display: inline-flex; align-items: center; justify-content: center; width: 100%; background: transparent; border: 1px solid rgba(255,255,255,0.2); border-radius: 100px; padding: 1rem; color: #fff; font-family: inherit; font-size: 0.95rem; font-weight: 600; cursor: pointer; transition: all 0.3s ease; text-decoration: none; }
  .btn:hover { background: #fff; color: #000; border-color: #fff; }
  .btn:active { transform: scale(0.97); }
  .btn:disabled { opacity: 0.2; cursor: not-allowed; pointer-events: none; }
  .status { margin-top: 1.5rem; padding: 1rem 1.25rem; border-radius: 12px; font-size: 0.875rem; font-weight: 500; text-align: center; display: none; }
  .status.success { background: rgba(255,255,255,0.08); color: #fff; display: block; }
  .status.error { background: rgba(207,102,121,0.12); color: rgba(207,102,121,0.9); display: block; }
  .back { display: inline-flex; align-items: center; gap: 0.5rem; font-size: 0.8rem; color: rgba(255,255,255,0.3); text-decoration: none; margin-bottom: 1.5rem; cursor: pointer; }
  .back:hover { color: rgba(255,255,255,0.6); }
</style>
""".trimIndent()

    fun getLandingHtml(): String = """
<!DOCTYPE html>
<html $htmlAttributes>
<head>
<title>Arvio – ${html(uiText("AI Subtitle Translation – API Key Setup", R.string.ai_page_title))}</title>
$sharedCss
<style>
  .provider-btn { display: flex; flex-direction: column; align-items: flex-start; width: 100%; background: rgba(255,255,255,0.04); border: 1px solid rgba(255,255,255,0.1); border-radius: 16px; padding: 1.25rem 1.5rem; color: #fff; font-family: inherit; cursor: pointer; transition: all 0.25s ease; text-decoration: none; margin-bottom: 1rem; }
  .provider-btn:hover { background: rgba(255,255,255,0.08); border-color: rgba(255,255,255,0.25); }
  .provider-btn .name { font-size: 1rem; font-weight: 600; margin-bottom: 0.25rem; }
  .provider-btn .model { font-size: 0.8rem; color: rgba(255,255,255,0.4); }
  .provider-btn .badge { font-size: 0.7rem; font-weight: 600; letter-spacing: 0.05em; padding: 0.2rem 0.6rem; border-radius: 100px; margin-bottom: 0.75rem; display: inline-block; }
  .badge-groq { background: rgba(100,200,160,0.15); color: #7ec8a0; }
  .badge-gemini { background: rgba(66,133,244,0.15); color: #6aabff; }
  .badge-claude { background: rgba(217,119,87,0.15); color: #e8a27f; }
</style>
</head>
<body>
<div class="page">
  <div class="header">
    <img src="/logo.png" alt="Arvio" class="header-logo">
    <p>${html(uiText("AI Subtitle Translation – API Key Setup", R.string.ai_page_title))}</p>
  </div>

  <p style="font-size:0.85rem; color:rgba(255,255,255,0.35); margin-bottom:1.5rem;">${html(uiText("Choose your AI provider to set its API key:", R.string.ai_page_choose))}</p>

  <a id="groqLink" href="/groq" class="provider-btn">
    <span class="badge badge-groq">${html(uiText("DEFAULT", R.string.ai_page_default))}</span>
    <span class="name">Groq</span>
    <span class="model">Llama 3.3 70B · ${html(uiText("Free tier: 1,000 requests/day", R.string.ai_page_free_limit))}</span>
  </a>

  <a id="geminiLink" href="/gemini" class="provider-btn">
    <span class="badge badge-gemini">${html(uiText("BETTER QUALITY", R.string.ai_page_better))}</span>
    <span class="name">Google Gemini</span>
    <span class="model">Gemini 3.5 Flash · ${html(uiText("Free tier available", R.string.ai_page_free))}</span>
  </a>

  <a id="claudeLink" href="/claude" class="provider-btn">
    <span class="badge badge-claude">${html(uiText("PAID", R.string.ai_page_paid))}</span>
    <span class="name">Anthropic Claude</span>
    <span class="model">Claude Haiku 5.5 · ${html(uiText("Paid API key", R.string.ai_page_paid_key))}</span>
  </a>
</div>
<script>
var t = new URLSearchParams(window.location.search).get('t') || '';
if (t) {
  ['groqLink','geminiLink','claudeLink'].forEach(function(id) {
    var a = document.getElementById(id);
    if (a) a.href = a.getAttribute('href') + '?t=' + encodeURIComponent(t);
  });
}
</script>
</body>
</html>
""".trimIndent()

    fun getGroqHtml(): String = """
<!DOCTYPE html>
<html $htmlAttributes>
<head>
<title>Arvio – ${html(uiText("%1\$s API Key", R.string.ai_page_label, "Groq"))}</title>
$sharedCss
</head>
<body>
<div class="page">
  <div class="header">
    <img src="/logo.png" alt="Arvio" class="header-logo">
    <p>${html(uiText("Set your %1\$s API Key", R.string.ai_page_set_key, "Groq"))}</p>
  </div>

  <a href="/" class="back">← ${html(uiText("Back", R.string.back))}</a>

  <label for="apiKey">${html(uiText("%1\$s API Key", R.string.ai_page_label, "Groq"))}</label>
  <input type="password" id="apiKey" placeholder="gsk_..." autocomplete="off" autocapitalize="off" spellcheck="false">
  <div class="show-toggle" onclick="toggleShow()">
    <svg id="eyeIcon" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
    <span id="showLabel">${html(uiText("Show key", R.string.ai_page_show_key))}</span>
  </div>

  <p class="hint">
    ${htmlWithLink("Get your free key at %1\$s", R.string.ai_page_get_free, "https://console.groq.com/keys", "console.groq.com/keys")}<br>
    ${html(uiText("Free tier: 1,000 requests/day", R.string.ai_page_free_limit))}
  </p>

  <button class="btn" id="saveBtn" onclick="saveKey()">${html(uiText("Save to TV", R.string.ai_page_save))}</button>
  <div class="status" id="status"></div>
</div>

<script>
var showing = false;
function toggleShow() {
  showing = !showing;
  document.getElementById('apiKey').type = showing ? 'text' : 'password';
  document.getElementById('showLabel').textContent = showing ? ${js(uiText("Hide key", R.string.ai_page_hide_key))} : ${js(uiText("Show key", R.string.ai_page_show_key))};
}
async function saveKey() {
  var key = document.getElementById('apiKey').value.trim();
  var btn = document.getElementById('saveBtn');
  var status = document.getElementById('status');
  btn.disabled = true;
  status.className = 'status';
  try {
    // Read pairing token from query param (encoded in the QR URL). The server
    // validates this token before accepting the key to reduce accidental/remote
    // submissions from other devices on the local network.
    var token = new URLSearchParams(window.location.search).get('t') || '';
    var res = await fetch('/api/key', { method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify({key: key, token: token}) });
    var data = await res.json();
    if (data.status === 'saved') {
      status.className = 'status success';
      status.textContent = key ? ${js(uiText("%1\$s API key saved to TV.", R.string.ai_page_saved, "Groq"))} : ${js(uiText("Key cleared.", R.string.ai_page_cleared))};
    } else { throw new Error(); }
  } catch(e) {
    status.className = 'status error';
    status.textContent = ${js(uiText("Failed to save. Make sure your phone and TV are on the same network.", R.string.ai_page_failed))};
  }
  btn.disabled = false;
}
document.getElementById('apiKey').addEventListener('keydown', function(e) { if (e.key === 'Enter') saveKey(); });
</script>
</body>
</html>
""".trimIndent()

    fun getGeminiHtml(): String = """
<!DOCTYPE html>
<html $htmlAttributes>
<head>
<title>Arvio – ${html(uiText("%1\$s API Key", R.string.ai_page_label, "Gemini"))}</title>
$sharedCss
</head>
<body>
<div class="page">
  <div class="header">
    <img src="/logo.png" alt="Arvio" class="header-logo">
    <p>${html(uiText("Set your %1\$s API Key", R.string.ai_page_set_key, "Google Gemini"))}</p>
  </div>

  <a href="/" class="back">← ${html(uiText("Back", R.string.back))}</a>

  <label for="apiKey">${html(uiText("%1\$s API Key", R.string.ai_page_label, "Google Gemini"))}</label>
  <input type="password" id="apiKey" placeholder="AIzaSy..." autocomplete="off" autocapitalize="off" spellcheck="false">
  <div class="show-toggle" onclick="toggleShow()">
    <svg id="eyeIcon" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
    <span id="showLabel">${html(uiText("Show key", R.string.ai_page_show_key))}</span>
  </div>

  <p class="hint">
    ${htmlWithLink("Get your free key at %1\$s", R.string.ai_page_get_free, "https://aistudio.google.com/apikey", "aistudio.google.com/apikey")}
  </p>

  <button class="btn" id="saveBtn" onclick="saveKey()">${html(uiText("Save to TV", R.string.ai_page_save))}</button>
  <div class="status" id="status"></div>
</div>

<script>
var showing = false;
function toggleShow() {
  showing = !showing;
  document.getElementById('apiKey').type = showing ? 'text' : 'password';
  document.getElementById('showLabel').textContent = showing ? ${js(uiText("Hide key", R.string.ai_page_hide_key))} : ${js(uiText("Show key", R.string.ai_page_show_key))};
}
async function saveKey() {
  var key = document.getElementById('apiKey').value.trim();
  var btn = document.getElementById('saveBtn');
  var status = document.getElementById('status');
  btn.disabled = true;
  status.className = 'status';
  try {
    var token = new URLSearchParams(window.location.search).get('t') || '';
    var res = await fetch('/api/key', { method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify({key: key, token: token}) });
    var data = await res.json();
    if (data.status === 'saved') {
      status.className = 'status success';
      status.textContent = key ? ${js(uiText("%1\$s API key saved to TV.", R.string.ai_page_saved, "Gemini"))} : ${js(uiText("Key cleared.", R.string.ai_page_cleared))};
    } else { throw new Error(); }
  } catch(e) {
    status.className = 'status error';
    status.textContent = ${js(uiText("Failed to save. Make sure your phone and TV are on the same network.", R.string.ai_page_failed))};
  }
  btn.disabled = false;
}
document.getElementById('apiKey').addEventListener('keydown', function(e) { if (e.key === 'Enter') saveKey(); });
</script>
</body>
</html>
""".trimIndent()

    fun getClaudeHtml(): String = """
<!DOCTYPE html>
<html $htmlAttributes>
<head>
<title>Arvio – ${html(uiText("%1\$s API Key", R.string.ai_page_label, "Claude"))}</title>
$sharedCss
</head>
<body>
<div class="page">
  <div class="header">
    <img src="/logo.png" alt="Arvio" class="header-logo">
    <p>${html(uiText("Set your %1\$s API Key", R.string.ai_page_set_key, "Anthropic Claude"))}</p>
  </div>

  <a href="/" class="back">← ${html(uiText("Back", R.string.back))}</a>

  <label for="apiKey">${html(uiText("%1\$s API Key", R.string.ai_page_label, "Anthropic"))}</label>
  <input type="password" id="apiKey" placeholder="sk-ant-..." autocomplete="off" autocapitalize="off" spellcheck="false">
  <div class="show-toggle" onclick="toggleShow()">
    <svg id="eyeIcon" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>
    <span id="showLabel">${html(uiText("Show key", R.string.ai_page_show_key))}</span>
  </div>

  <p class="hint">
    ${htmlWithLink("Create a key at %1\$s (paid, pay-as-you-go)", R.string.ai_page_create_paid, "https://console.anthropic.com/settings/keys", "console.anthropic.com")}
  </p>

  <button class="btn" id="saveBtn" onclick="saveKey()">${html(uiText("Save to TV", R.string.ai_page_save))}</button>
  <div class="status" id="status"></div>
</div>

<script>
var showing = false;
function toggleShow() {
  showing = !showing;
  document.getElementById('apiKey').type = showing ? 'text' : 'password';
  document.getElementById('showLabel').textContent = showing ? ${js(uiText("Hide key", R.string.ai_page_hide_key))} : ${js(uiText("Show key", R.string.ai_page_show_key))};
}
async function saveKey() {
  var key = document.getElementById('apiKey').value.trim();
  var btn = document.getElementById('saveBtn');
  var status = document.getElementById('status');
  btn.disabled = true;
  status.className = 'status';
  try {
    var token = new URLSearchParams(window.location.search).get('t') || '';
    var res = await fetch('/api/key', { method: 'POST', headers: {'Content-Type':'application/json'}, body: JSON.stringify({key: key, token: token}) });
    var data = await res.json();
    if (data.status === 'saved') {
      status.className = 'status success';
      status.textContent = key ? ${js(uiText("%1\$s API key saved to TV.", R.string.ai_page_saved, "Claude"))} : ${js(uiText("Key cleared.", R.string.ai_page_cleared))};
    } else { throw new Error(); }
  } catch(e) {
    status.className = 'status error';
    status.textContent = ${js(uiText("Failed to save. Make sure your phone and TV are on the same network.", R.string.ai_page_failed))};
  }
  btn.disabled = false;
}
document.getElementById('apiKey').addEventListener('keydown', function(e) { if (e.key === 'Enter') saveKey(); });
</script>
</body>
</html>
""".trimIndent()
}
