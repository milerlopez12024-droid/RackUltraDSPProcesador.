package com.proaudio.rackultra.audio

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess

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
     * Crea un proceso remoto mediante Shizuku usando reflexión para evitar
     * el bloqueo de visibilidad privada en versiones recientes de la API.
     */
    private fun createShizukuProcess(
        cmd: Array<String>,
        env: Array<String>? = null,
        dir: String? = null
    ): ShizukuRemoteProcess {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        method.isAccessible = true
        return method.invoke(null, cmd, env, dir) as ShizukuRemoteProcess
    }

    /**
     * Silencia la salida directa de apps externas usando privilegios de Shizuku
     * cuando está en Modo Shizuku Exclusivo, dejando solo la salida del AudioTrack DSP.
     */
    fun applyExclusiveMuteForExternalApps(enableMute: Boolean) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (enableMute) {
            if (savedMusicVolume == null) {
                savedMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            if (hasShizukuPermission()) {
                runCatching {
                    // Mute external media playback via shell cmd media_session/audio if permitted
                    val process = createShizukuProcess(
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
