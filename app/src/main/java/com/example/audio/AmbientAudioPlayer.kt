package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class AmbientSound {
    OFF, RAIN, BROWN_NOISE
}

class AmbientAudioPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playbackJob: Job? = null
    private var audioTrack: AudioTrack? = null

    fun setSound(sound: AmbientSound) {
        stop()
        if (sound == AmbientSound.OFF) return

        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        track.play()

        playbackJob = scope.launch {
            val buffer = ShortArray(2048)
            var lastOut = 0.0
            var filter = 0.0
            while (isActive) {
                for (i in buffer.indices) {
                    val white = Random.nextDouble(-1.0, 1.0)
                    val sample = when (sound) {
                        AmbientSound.BROWN_NOISE -> {
                            lastOut = (lastOut + 0.02 * white) / 1.02
                            (lastOut * 1.4).coerceIn(-0.45, 0.45)
                        }
                        AmbientSound.RAIN -> {
                            filter = filter * 0.85 + white * 0.15
                            (filter * 0.65).coerceIn(-0.35, 0.35)
                        }
                        AmbientSound.OFF -> 0.0
                    }
                    buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                }
                track.write(buffer, 0, buffer.size)
            }
        }
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        audioTrack?.run {
            try {
                stop()
                release()
            } catch (_: Exception) {
            }
        }
        audioTrack = null
    }
}
