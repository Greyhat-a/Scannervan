package com.scannervan.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin

/** Beeps, spoken announcements and vibration for Find mode. All outputs fail quietly if unavailable. */
@Singleton
class FindAudio @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lock = Any()
    private var track: AudioTrack? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val vibrator: Vibrator? =
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator

    val hasVibrator: Boolean get() = vibrator?.hasVibrator() == true

    fun open() {
        synchronized(lock) {
            if (track == null) {
                track = try {
                    val minBuf = AudioTrack.getMinBufferSize(
                        SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    )
                    val t = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build(),
                        )
                        .setBufferSizeInBytes(maxOf(minBuf, SAMPLE_RATE))
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                    t.play()
                    t
                } catch (_: Exception) {
                    null
                }
            }
            if (tts == null) {
                tts = try {
                    TextToSpeech(context) { status ->
                        ttsReady = status == TextToSpeech.SUCCESS
                        if (ttsReady) tts?.language = Locale.getDefault()
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    /** Plays one short beep. Blocks briefly while the samples are written, so call off the main thread. */
    fun beep(frequencyHz: Int, volume: Float, durationMs: Int = 70) {
        val t = synchronized(lock) { track } ?: return
        val count = SAMPLE_RATE * durationMs / 1000
        val buf = ShortArray(count)
        val fade = SAMPLE_RATE * 5 / 1000
        val amp = (volume.coerceIn(0f, 1f) * 0.8f * Short.MAX_VALUE).toDouble()
        for (i in 0 until count) {
            val envelope = when {
                i < fade -> i.toDouble() / fade
                i > count - fade -> (count - i).toDouble() / fade
                else -> 1.0
            }
            buf[i] = (sin(2.0 * PI * frequencyHz * i / SAMPLE_RATE) * amp * envelope).toInt().toShort()
        }
        try {
            t.write(buf, 0, buf.size)
        } catch (_: Exception) {
        }
    }

    fun speak(text: String) {
        val engine = synchronized(lock) { tts }
        if (engine != null && ttsReady) {
            try {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "scanner-van")
            } catch (_: Exception) {
            }
        }
    }

    fun vibrate(durationMs: Long = 35L) {
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    fun close() {
        synchronized(lock) {
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
            track = null
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Exception) {
            }
            tts = null
            ttsReady = false
        }
    }

    private companion object {
        const val SAMPLE_RATE = 22_050
    }
}
