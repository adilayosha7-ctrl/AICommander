package com.abdullah.aicommander

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * A short original three-second melodic alert for smart dot events.
 * Generated locally; no audio asset or network access is required.
 */
internal object SmartAlertSound {
    private const val SAMPLE_RATE = 44100
    private const val DURATION_SECONDS = 3
    private const val NOTE_SECONDS = 0.5

    fun play(context: android.content.Context) {
        Thread({
            var track: AudioTrack? = null
            try {
                val sampleCount = SAMPLE_RATE * DURATION_SECONDS
                val pcm = ShortArray(sampleCount)
                // A bright, gentle six-note notification melody (C5, E5, G5, E5, A5, G5).
                val notes = doubleArrayOf(523.25, 659.25, 783.99, 659.25, 880.00, 783.99)
                for (i in 0 until sampleCount) {
                    val noteIndex = (i / (SAMPLE_RATE * NOTE_SECONDS).toInt()).coerceIn(0, notes.lastIndex)
                    val noteStart = (noteIndex * SAMPLE_RATE * NOTE_SECONDS).toInt()
                    val local = i - noteStart
                    val noteLength = (SAMPLE_RATE * NOTE_SECONDS).toInt()
                    val t = local.toDouble() / SAMPLE_RATE
                    val attack = (local.toDouble() / (SAMPLE_RATE * 0.025)).coerceIn(0.0, 1.0)
                    val release = ((noteLength - local).toDouble() / (SAMPLE_RATE * 0.045)).coerceIn(0.0, 1.0)
                    val envelope = minOf(attack, release)
                    val fundamental = sin(2.0 * PI * notes[noteIndex] * t)
                    val harmonic = 0.22 * sin(2.0 * PI * notes[noteIndex] * 2.0 * t)
                    val sample = (fundamental + harmonic) * envelope * 0.62
                    pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }

                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
                track.setVolume(1.0f)
                track.play()

                val deadline = System.currentTimeMillis() + 4000L
                while (track.playbackHeadPosition < sampleCount && System.currentTimeMillis() < deadline) {
                    Thread.sleep(12L)
                }
            } catch (_: Exception) {
                // Alerts must never interrupt the floating-dot workflow.
            } finally {
                try { track?.stop() } catch (_: Exception) { }
                try { track?.release() } catch (_: Exception) { }
            }
        }, "AICommander-SmartAlert").start()
    }
}
