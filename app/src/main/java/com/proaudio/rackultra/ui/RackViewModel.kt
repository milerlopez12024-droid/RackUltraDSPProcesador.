package com.proaudio.rackultra.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.proaudio.rackultra.audio.AudioCaptureService
import com.proaudio.rackultra.audio.GlobalSessionDspEngine
import com.proaudio.rackultra.audio.LocalPlayerManager
import com.proaudio.rackultra.audio.ShizukuAudioController
import com.proaudio.rackultra.audio.TrackItem
import com.proaudio.rackultra.dsp.AudioRoutingMode
import com.proaudio.rackultra.dsp.DspParameters
import com.proaudio.rackultra.dsp.DspTelemetry
import com.proaudio.rackultra.dsp.Float32DspChain
import com.proaudio.rackultra.dsp.RackModuleId
import com.proaudio.rackultra.dsp.RackSkin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RackUiState(
    val activeSide: Int = 0, // 0 = LADO 1 PROCESADORES, 1 = LADO 2 CONTROLES
    val skin: RackSkin = RackSkin.STUDIO_DARK,
    val routingMode: AudioRoutingMode = AudioRoutingMode.SHIZUKU_EXCLUSIVE,
    val params: DspParameters = DspParameters(),
    val telemetry: DspTelemetry = DspTelemetry(),
    val fullscreenModule: RackModuleId? = null,
    val animationsEnabled: Boolean = true,
    val shizukuAvailable: Boolean = false,
    val shizukuGranted: Boolean = false,
    val captureActive: Boolean = false,
    val globalSessionActive: Boolean = false,
    val lipSyncMs: Float = 0f,
    val isPlayingLocal: Boolean = false,
    val currentTrackTitle: String = "Sin pista cargada",
    val currentTrackIndex: Int = -1,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playlist: List<TrackItem> = emptyList()
)

class RackViewModel(application: Application) : AndroidViewModel(application) {

    val dspChain = Float32DspChain(44100f)
    private val shizukuController = ShizukuAudioController(application)
    private val globalSessionEngine = GlobalSessionDspEngine()

    private val _uiState = MutableStateFlow(RackUiState())
    val uiState: StateFlow<RackUiState> = _uiState.asStateFlow()

    private val playerManager = LocalPlayerManager(application, dspChain) { playing, title, idx, dur ->
        _uiState.update {
            it.copy(
                isPlayingLocal = playing,
                currentTrackTitle = title,
                currentTrackIndex = idx,
                durationMs = dur
            )
        }
    }

    init {
        AudioCaptureService.sharedDspChain = dspChain
        refreshShizukuStatus()

        // 60 FPS lock-free telemetry polling loop for Compose Canvas
        viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                if (state.animationsEnabled) {
                    val t = dspChain.getTelemetry()
                    _uiState.update {
                        it.copy(
                            telemetry = t,
                            currentPositionMs = playerManager.getCurrentPositionMs(),
                            durationMs = playerManager.getDurationMs()
                        )
                    }
                }
                delay(16L) // ~60 FPS
            }
        }
    }

    fun setSide(side: Int) {
        _uiState.update { it.copy(activeSide = side) }
    }

    fun setSkin(skin: RackSkin) {
        _uiState.update { it.copy(skin = skin) }
    }

    fun setRoutingMode(mode: AudioRoutingMode) {
        _uiState.update { it.copy(routingMode = mode) }
        if (mode == AudioRoutingMode.ZERO_LATENCY_SESSION) {
            stopExternalCapture()
            startGlobalSession()
        } else {
            stopGlobalSession()
        }
    }

    fun setFullscreenModule(module: RackModuleId?) {
        _uiState.update { it.copy(fullscreenModule = module) }
    }

    fun toggleAnimations() {
        _uiState.update { it.copy(animationsEnabled = !it.animationsEnabled) }
    }

    fun updateLipSync(ms: Float) {
        _uiState.update { it.copy(lipSyncMs = ms) }
    }

    fun updateParams(transform: (DspParameters) -> DspParameters) {
        _uiState.update { state ->
            val updated = transform(state.params)
            dspChain.updateParameters(updated)
            if (state.globalSessionActive) {
                globalSessionEngine.applyParameters(updated)
            }
            state.copy(params = updated)
        }
    }

    fun toggleMasterBypass() {
        updateParams { it.copy(masterBypass = !it.masterBypass) }
    }

    fun refreshShizukuStatus() {
        _uiState.update {
            it.copy(
                shizukuAvailable = shizukuController.isShizukuAvailable(),
                shizukuGranted = shizukuController.hasShizukuPermission()
            )
        }
    }

    fun requestShizukuPermission() {
        shizukuController.requestPermission()
        refreshShizukuStatus()
    }

    fun startExternalCapture(resultCode: Int, data: Intent) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START
            putExtra(AudioCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(AudioCaptureService.EXTRA_RESULT_DATA, data)
        }
        ctx.startForegroundService(intent)
        _uiState.update { it.copy(captureActive = true) }
    }

    fun stopExternalCapture() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_STOP
        }
        ctx.startService(intent)
        _uiState.update { it.copy(captureActive = false) }
    }

    fun startGlobalSession() {
        globalSessionEngine.start(_uiState.value.params) { fft ->
            _uiState.update { state ->
                state.copy(telemetry = state.telemetry.copy(fftSpectrum = fft))
            }
        }
        _uiState.update { it.copy(globalSessionActive = true) }
    }

    fun stopGlobalSession() {
        globalSessionEngine.stop()
        _uiState.update { it.copy(globalSessionActive = false) }
    }

    fun loadLocalTracks(uris: List<Uri>) {
        playerManager.setPlaylist(uris)
        _uiState.update { it.copy(playlist = playerManager.getTracks()) }
    }

    fun playTrackAt(index: Int) = playerManager.playTrackAt(index)
    fun playLocal() = playerManager.play()
    fun pauseLocal() = playerManager.pause()
    fun stopLocal() = playerManager.stop()
    fun nextLocal() = playerManager.next()
    fun prevLocal() = playerManager.previous()
    fun seekLocal(ms: Long) = playerManager.seekTo(ms)

    override fun onCleared() {
        playerManager.release()
        globalSessionEngine.stop()
        super.onCleared()
    }
}
