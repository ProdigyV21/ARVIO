@file:Suppress("unused", "UNUSED_PARAMETER")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import platform.AVFAudio.*
import platform.Foundation.NSError
import platform.Foundation.NSLocale
import platform.Foundation.NSTimer
import platform.Speech.*
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

object RecognizerIntent { const val ACTION_RECOGNIZE_SPEECH = "android.speech.action.RECOGNIZE_SPEECH"; const val EXTRA_LANGUAGE_MODEL = "android.speech.extra.LANGUAGE_MODEL"; const val LANGUAGE_MODEL_FREE_FORM = "free_form"; const val LANGUAGE_MODEL_WEB_SEARCH = "web_search"; const val EXTRA_PARTIAL_RESULTS = "android.speech.extra.PARTIAL_RESULTS"; const val EXTRA_MAX_RESULTS = "android.speech.extra.MAX_RESULTS"; const val EXTRA_LANGUAGE = "android.speech.extra.LANGUAGE"; const val EXTRA_PROMPT = "android.speech.extra.PROMPT"; const val EXTRA_RESULTS = "android.speech.extra.RESULTS"; const val EXTRA_PREFER_OFFLINE = "android.speech.extra.PREFER_OFFLINE" }
interface RecognitionListener { fun onReadyForSpeech(params: Bundle?); fun onBeginningOfSpeech(); fun onRmsChanged(rmsdB: Float); fun onBufferReceived(buffer: ByteArray?); fun onEndOfSpeech(); fun onError(error: Int); fun onResults(results: Bundle?); fun onPartialResults(partialResults: Bundle?); fun onEvent(eventType: Int, params: Bundle?) }
/** Listens with the microphone and iOS's own speech recognition. Stops by itself after a silence, like Android. */
class SpeechRecognizer private constructor() {
    private var l: RecognitionListener? = null; private var engine: AVAudioEngine? = null; private var ask: SFSpeechAudioBufferRecognitionRequest? = null; private var task: SFSpeechRecognitionTask? = null; private var quiet: NSTimer? = null; private var last = ""; private var done = true; private var was: String? = null
    fun setRecognitionListener(x: RecognitionListener?) { l = x }
    private fun ui(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)
    fun startListening(i: Intent) { done = false; last = ""; SFSpeechRecognizer.requestAuthorization { s -> ui { if (!done) { if (s != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) fail(ERROR_INSUFFICIENT_PERMISSIONS) else open(i.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)) } } } }
    private fun open(lang: String?) {
        val r = lang?.let { SFSpeechRecognizer(NSLocale(it)) } ?: SFSpeechRecognizer(); if (!r.available) return fail(ERROR_NETWORK)
        val a = AVAudioSession.sharedInstance(); was = a.category; a.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionModeMeasurement, AVAudioSessionCategoryOptionDuckOthers or AVAudioSessionCategoryOptionDefaultToSpeaker, null); a.setActive(true, null)
        val q = SFSpeechAudioBufferRecognitionRequest(); q.shouldReportPartialResults = true; ask = q; val e = AVAudioEngine(); engine = e; val n = e.inputNode; val f = n.outputFormatForBus(0u); if (f.sampleRate <= 0.0) return fail(ERROR_AUDIO)
        n.installTapOnBus(0u, 1024u, f) { b, _ -> if (b != null) q.appendAudioPCMBuffer(b) }; e.prepare(); if (!e.startAndReturnError(null)) return fail(ERROR_AUDIO)
        l?.onReadyForSpeech(Bundle()); wait(6.0)
        task = r.recognitionTaskWithRequest(q) { o, x -> ui { if (!done) { val t = o?.bestTranscription?.formattedString
            if (t != null && t.isNotEmpty()) { if (last.isEmpty()) l?.onBeginningOfSpeech(); last = t; l?.onPartialResults(words(t)); wait(1.6) }
            if (o?.final == true) finish() else if (x != null) { if (last.isNotEmpty()) finish() else fail(code(x)) } } } }
    }
    private fun code(e: NSError) = if (e.code == 1110L || e.code == 203L || e.code == 216L) ERROR_NO_MATCH else if (e.domain == "NSURLErrorDomain") ERROR_NETWORK else ERROR_SERVER
    private fun wait(s: Double) { quiet?.invalidate(); quiet = NSTimer.scheduledTimerWithTimeInterval(s, false) { stopListening() } }
    private fun words(t: String) = Bundle().apply { putStringArrayList(RESULTS_RECOGNITION, arrayListOf(t)) }
    private fun close() { quiet?.invalidate(); quiet = null; engine?.let { it.inputNode.removeTapOnBus(0u); it.stop() }; engine = null; ask?.endAudio(); ask = null; was?.let { c -> AVAudioSession.sharedInstance().setCategory(c, null) }; was = null }
    private fun finish() { if (done) return; done = true; close(); task?.cancel(); task = null; l?.onResults(words(last)) }
    private fun fail(e: Int) { if (done) return; done = true; close(); task?.cancel(); task = null; l?.onError(e) }
    fun stopListening() { if (done) return; l?.onEndOfSpeech(); if (last.isNotEmpty()) finish() else { close(); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (last.isNotEmpty()) finish() else fail(ERROR_NO_MATCH) }, 700) } }
    fun cancel() { done = true; close(); task?.cancel(); task = null }; fun destroy() { cancel(); l = null }
    companion object { const val RESULTS_RECOGNITION = "results_recognition"; const val CONFIDENCE_SCORES = "confidence_scores"; const val ERROR_NETWORK_TIMEOUT = 1; const val ERROR_NETWORK = 2; const val ERROR_AUDIO = 3; const val ERROR_SERVER = 4; const val ERROR_CLIENT = 5; const val ERROR_SPEECH_TIMEOUT = 6; const val ERROR_NO_MATCH = 7; const val ERROR_RECOGNIZER_BUSY = 8; const val ERROR_INSUFFICIENT_PERMISSIONS = 9; fun isRecognitionAvailable(c: Context) = true; fun createSpeechRecognizer(c: Context) = SpeechRecognizer() }
}
