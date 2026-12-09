package com.proaudio.rackultra.audio

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import rikka.shizuku.Shizuku

/**
 * Integración real con Shizuku (rikka.shizuku) para elevar privilegios sin root
 * y controlar el enrutamiento / silencio de apps externas evitando sonido doble.
 */
class ShizukuAudioController(private val context: Context) {

    private var savedMusicVolume: Int? = null

    fun isShizukuAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasShizukuPermission(): Boolean {
        if (!isShizukuAvailable()) return false
        return try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun requestPermission(requestCode: Int = 9001) {
        if (isShizukuAvailable() && !hasShizukuPermission()) {
            Shizuku.requestPermission(requestCode)
        }
    }

    /**
     * Silencia la salida directa de apps externas usando privilegios de Shizuku
     * cuando está en Modo Shizuku Exclusivo, dejando solo la salida del AudioTrack DSP.
     */
    fun applyExclusiveMuteForExternalApp(enableMute: Boolean) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (enableMute) {
            if (savedMusicVolume == null) {
                savedMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            if (hasShizukuPermission()) {
                runCatching {
                    // Mute external media playback via shell cmd media_session/audio if permitted
                    val process = Shizuku.newProcess(
                        arrayOf("sh", "-c", "cmd audio set-force-use MEDIA 0"),
                        null,
                        null
                    )
                    process.waitFor()
                }
            }
        } else {
            savedMusicVolume?.let { prevVol ->
                runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, prevVol, 0)
                }
                savedMusicVolume = null
            }
        }
    }
}
