package com.jondude.lifeos.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/** Atlas's voice: the phone's own speech engine. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    val speaking = MutableStateFlow(false)
    private var onDone: (() -> Unit)? = null

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { st ->
            ready = st == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.03f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { speaking.value = true }
                    override fun onDone(id: String?) { speaking.value = false; onDone?.invoke(); onDone = null }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { speaking.value = false; onDone = null }
                })
            }
        }
    }

    fun speak(text: String, then: (() -> Unit)? = null) {
        val t = tts
        if (!ready || t == null || text.isBlank()) { then?.invoke(); return }
        onDone = then
        val clean = text.replace(Regex("[*_#`>]"), "").take(3000)
        t.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "atlas-${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
        speaking.value = false
        onDone = null
    }
}

/** One utterance at a time through Android's speech recognizer. Must be used from the main thread. */
class Listener(private val ctx: Context) {
    val listening = MutableStateFlow(false)
    val partial = MutableStateFlow("")
    val level = MutableStateFlow(0f)
    private var sr: SpeechRecognizer? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun listen(onResult: (String?) -> Unit) {
        cancel()
        if (!available) { onResult(null); return }
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        sr = r
        var delivered = false
        fun deliver(s: String?) {
            if (delivered) return
            delivered = true
            listening.value = false
            level.value = 0f
            onResult(s)
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening.value = true; partial.value = "" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { level.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening.value = false }
            override fun onError(error: Int) { deliver(null) }
            override fun onResults(results: Bundle?) {
                deliver(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial.value = it }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
        try { r.startListening(i) } catch (_: Exception) { deliver(null) }
    }

    fun cancel() {
        sr?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        sr = null
        listening.value = false
    }
}

/** "Atlas, add milk" -> "add milk"; "hey Atlas" -> ""; anything without the wake word -> null. */
object WakeWord {
    private val RX = Regex("^\\s*(hey\\s+|ok\\s+|okay\\s+)?(atlas|at last|atlases)\\b[,.!?]?\\s*", RegexOption.IGNORE_CASE)
    fun strip(heard: String): String? = RX.find(heard)?.let { heard.substring(it.range.last + 1).trim() }
}
