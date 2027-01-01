package com.lookup.dictionary.ui.util

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import com.lookup.dictionary.domain.util.TextSanitizer
import java.util.Locale

/**
 * Plays word pronunciation via real audio URL when available, with automatic
 * offline Android TextToSpeech fallback (supporting English and Arabic).
 */
class PronunciationPlayer(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    @Volatile
    private var pendingWord: String? = null
    private var mediaPlayer: MediaPlayer? = null

    fun speak(word: String, audioUrl: String? = null) {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) return

        stopMediaPlayer()

        if (!audioUrl.isNullOrBlank()) {
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setDataSource(audioUrl)
                    setOnPreparedListener { start() }
                    setOnCompletionListener { releaseSafely(it) }
                    setOnErrorListener { player, _, _ ->
                        releaseSafely(player)
                        speakWithTts(cleaned)
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
                return
            } catch (_: Throwable) {
                stopMediaPlayer()
            }
        }

        speakWithTts(cleaned)
    }

    private fun speakWithTts(word: String) {
        if (tts == null) {
            pendingWord = word
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    val queued = pendingWord
                    pendingWord = null
                    if (!queued.isNullOrBlank()) {
                        dispatchTts(queued)
                    }
                }
            }
            return
        }

        if (ttsReady) {
            dispatchTts(word)
        } else {
            pendingWord = word
        }
    }

    private fun dispatchTts(word: String) {
        val engine = tts ?: return
        val locale = if (TextSanitizer.containsArabic(word)) {
            Locale("ar")
        } else {
            Locale.US
        }
        val langResult = engine.setLanguage(locale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.ENGLISH)
        }
        engine.speak(word, TextToSpeech.QUEUE_FLUSH, null, "lookup_pronounce_${System.currentTimeMillis()}")
    }

    private fun stopMediaPlayer() {
        mediaPlayer?.let { releaseSafely(it) }
        mediaPlayer = null
    }

    private fun releaseSafely(player: MediaPlayer) {
        runCatching {
            if (player.isPlaying) player.stop()
            player.release()
        }
        if (mediaPlayer === player) {
            mediaPlayer = null
        }
    }

    fun stop() {
        pendingWord = null
        stopMediaPlayer()
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }
}
