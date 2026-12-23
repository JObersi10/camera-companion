package io.github.jobersi10.cameracompanion

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only the kind of recognition that Android promises to do on the phone itself. Other phones do not get the button. */
fun canHearNotes(context: Context) = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

/** Listens until the speaker pauses. [onPart] gets what was understood so far. Null if nothing was. */
suspend fun hearNote(context: Context, onPart: (String) -> Unit): String? {
    if (!canHearNotes(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return withContext(Dispatchers.Main) {
        val done = CompletableDeferred<String?>()
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            private fun textOf(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }
            override fun onResults(results: Bundle?) { done.complete(textOf(results)) }
            override fun onPartialResults(results: Bundle?) { textOf(results)?.let(onPart) }
            override fun onError(error: Int) { done.complete(null) }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(level: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(type: Int, params: Bundle?) = Unit
        })
        try {
            recognizer.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
            )
            done.await()
        } finally {
            recognizer.destroy()
        }
    }
}
