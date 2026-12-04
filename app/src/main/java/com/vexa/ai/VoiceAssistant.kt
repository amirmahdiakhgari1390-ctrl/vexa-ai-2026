package com.vexa.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * صحبت با Vexa: گوش دادن (Speech-to-Text) + پاسخ صوتی (TTS)
 * روی بسیاری از گوشی‌ها بخشی از تشخیص گفتار آفلاین هم کار می‌کند.
 */
class VoiceAssistant(
    private val ctx: Context,
    private val onPartial: (String) -> Unit = {},
    private val onResult: (String) -> Unit,
    private val onListening: (Boolean) -> Unit = {},
    private val onError: (String) -> Unit = {}
) {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private var readyTts = false

    init {
        tts = TextToSpeech(ctx) { status ->
            readyTts = status == TextToSpeech.SUCCESS
            if (readyTts) {
                val fa = Locale("fa", "IR")
                val res = tts?.setLanguage(fa)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
            }
        }
        if (SpeechRecognizer.isRecognitionAvailable(ctx)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
                setRecognitionListener(listener)
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { onListening(true) }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { onListening(false) }
        override fun onError(error: Int) {
            onListening(false)
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "چیزی شنیده نشد"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "زمان صحبت تمام شد"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "برای تشخیص گفتار به اینترنت نیاز است (یا بسته زبان آفلاین نصب کنید)"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "مجوز میکروفون لازم است"
                else -> "خطای تشخیص گفتار ($error)"
            }
            onError(msg)
        }
        override fun onResults(results: Bundle?) {
            onListening(false)
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) onResult(text) else onError("متن خالی بود")
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) onPartial(text)
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun startListening(preferPersian: Boolean = true) {
        val r = recognizer
        if (r == null) {
            onError("تشخیص گفتار روی این دستگاه در دسترس نیست")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (preferPersian) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
            }
        }
        try {
            r.startListening(intent)
            onListening(true)
        } catch (e: Exception) {
            onError(e.message ?: "خطا در شروع گوش دادن")
        }
    }

    fun stopListening() {
        try { recognizer?.stopListening() } catch (_: Exception) {}
        onListening(false)
    }

    fun speak(text: String, isFa: Boolean = true) {
        if (!readyTts || text.isBlank()) return
        val clean = text
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("https?://\\S+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(800)
        if (clean.isEmpty()) return
        if (isFa) tts?.setLanguage(Locale("fa", "IR"))
        else tts?.setLanguage(Locale.US)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "vexa_tts")
    }

    fun stopSpeaking() {
        try { tts?.stop() } catch (_: Exception) {}
    }

    fun destroy() {
        try { recognizer?.destroy() } catch (_: Exception) {}
        try { tts?.shutdown() } catch (_: Exception) {}
        recognizer = null
        tts = null
    }
}
