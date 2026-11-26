package com.fastchat.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Thin wrapper around Android speech recognition (works for Hindi, Kannada, etc.). */
class VoiceInput(
    private val ctx: Context,
    private val cbPartial: (String) -> Unit,
    private val cbFinal: (String) -> Unit,
    private val cbError: (String) -> Unit,
    private val cbListening: (Boolean) -> Unit
) {
    private var rec: SpeechRecognizer? = null
    var active = false
        private set

    private fun message(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Didn't catch that. Tap the mic and speak again."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission needed. Open the FastChat app and allow it."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "Speech service needs internet. Check your connection."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mic is busy. Try again."
        12, 13 -> "This language is not available in your phone's speech service."
        else -> "Speech error ($code). Try again."
    }

    fun start(languageTag: String) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            cbError("Speech recognition is not available on this phone.")
            return
        }
        destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                active = true
                cbListening(true)
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                active = false
                cbListening(false)
                cbError(message(error))
            }

            override fun onResults(results: Bundle?) {
                active = false
                cbListening(false)
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) cbError(message(SpeechRecognizer.ERROR_NO_MATCH)) else cbFinal(t)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) cbPartial(t)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        // Wait for the person to finish: do not cut off on short pauses.
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
        r.startListening(i)
        active = true
        cbListening(true)
    }

    /** Stop listening but still deliver what was heard. */
    fun stop() {
        rec?.stopListening()
    }

    fun destroy() {
        active = false
        rec?.destroy()
        rec = null
    }
}
