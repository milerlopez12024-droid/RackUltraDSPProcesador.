package com.proaudio.rackultra.audio

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import androidx.core.app.NotificationCompat
import com.proaudio.rackultra.dsp.Float32DspChain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground Service para captura AudioPlaybackCapture (YouTube, Spotify, etc.)
 * procesada en tiempo real por Float32DspChain y reproducida en baja latencia
 * excluyendo el propio UID (.excludeUid(Process.myUid())) para evitar bucles.
 */
class AudioCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.proaudio.rackultra.action.START_CAPTURE"
        const val ACTION_STOP = "com.proaudio.rackultra.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val CHANNEL_ID = "pro_audio_rack_dsp_channel"
        private const val NOTIFICATION_ID = 4096

        @Volatile
        var sharedDspChain: Float32DspChain? = null
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private lateinit var shizukuController: ShizukuAudioController

    override fun onCreate() {
        super.onCreate()
        shizukuController = ShizukuAudioController(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val resultData = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                startForegroundNotification()
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    startAudioCapturePipeline(resultCode, resultData)
                }
            }
            ACTION_STOP -> {
                stopAudioCapturePipeline()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ProAudioRack Ultra DSP Engine",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ProAudioRack Ultra DSP")
            .setContentText("Motor Float32 DSP activo en segundo plano")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startAudioCapturePipeline(resultCode: Int, resultData: Intent) {
        stopAudioCapturePipeline()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, resultData)
        val projection = mediaProjection ?: return

        val sampleRate = 44100
        val dspChain = sharedDspChain ?: Float32DspChain(sampleRate.toFloat())
        dspChain.setSampleRate(sampleRate.toFloat())

        // Exclude our own UID to strictly prevent feedback loops / double audio
        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .excludeUid(Process.myUid())
            .build()

        val format16 = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()

        val minBufBytes = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        try {
            audioRecord = AudioRecord.Builder()
                .setAudioFormat(format16)
                .setBufferSizeInBytes(minBufBytes * 2)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()
        } catch (_: SecurityException) {
            return
        }

        // MediaTek Helio G99 safe 16-bit PCM output with LOW_LATENCY mode
        val outFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(outFormat)
            .setBufferSizeInBytes(minBufBytes * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        shizukuController.applyExclusiveMuteForExternalApp(true)

        audioRecord?.startRecording()
        audioTrack?.play()

        captureJob = serviceScope.launch(Dispatchers.Default) {
            val shortBuf = ShortArray(minBufBytes / 2)
            val floatBuf = FloatArray(shortBuf.size)
            while (isActive) {
                val readSamples = audioRecord?.read(shortBuf, 0, shortBuf.size) ?: -1
                if (readSamples > 0) {
                    for (i in 0 until readSamples) {
                        floatBuf[i] = shortBuf[i] / 32768.0f
                    }
                    dspChain.processInterleaved(floatBuf, readSamples, 2)
                    for (i in 0 until readSamples) {
                        shortBuf[i] = (floatBuf[i].coerceIn(-1.0f, 1.0f) * 32767.0f).toInt().toShort()
                    }
                    audioTrack?.write(shortBuf, 0, readSamples)
                }
            }
        }
    }

    private fun stopAudioCapturePipeline() {
        captureJob?.cancel()
        captureJob = null
        runCatching { audioRecord?.stop(); audioRecord?.release() }
        audioRecord = null
        runCatching { audioTrack?.stop(); audioTrack?.release() }
        audioTrack = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        shizukuController.applyExclusiveMuteForExternalApp(false)
    }

    override fun onDestroy() {
        stopAudioCapturePipeline()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
