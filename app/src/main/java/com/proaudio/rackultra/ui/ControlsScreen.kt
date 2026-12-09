package com.proaudio.rackultra.ui

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proaudio.rackultra.dsp.AudioRoutingMode
import com.proaudio.rackultra.dsp.RackSkin

@Composable
fun ControlsScreen(
    uiState: RackUiState,
    palette: SkinPalette,
    viewModel: RackViewModel
) {
    val context = LocalContext.current

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.loadLocalTracks(uris)
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.startExternalCapture(result.resultCode, data)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Skin selector
        ControlCard(title = "CARÁTULA / SKIN DEL RACK (LADO 1)", palette = palette) {
            RackSkin.entries.forEach { skin ->
                val selected = uiState.skin == skin
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) palette.accentCyan.copy(alpha = 0.14f) else Color.Transparent)
                        .border(1.dp, if (selected) palette.accentCyan else palette.border, RoundedCornerShape(8.dp))
                        .clickable { viewModel.setSkin(skin) }
                        .padding(12.dp)
                ) {
                    Text(
                        text = skin.label,
                        color = if (selected) palette.accentCyan else palette.textPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // 2. Shizuku & Global Audio Routing
        ControlCard(title = "MOTOR SHIZUKU & AUDIO GLOBAL (YOUTUBE / SPOTIFY)", palette = palette) {
            AudioRoutingMode.entries.forEach { mode ->
                val selected = uiState.routingMode == mode
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) palette.accentCyan.copy(alpha = 0.14f) else Color.Transparent)
                        .border(1.dp, if (selected) palette.accentCyan else palette.border, RoundedCornerShape(8.dp))
                        .clickable { viewModel.setRoutingMode(mode) }
                        .padding(10.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) palette.accentCyan else palette.textPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (uiState.shizukuGranted) "SHIZUKU: ACTIVO" else if (uiState.shizukuAvailable) "SHIZUKU: SIN PERMISO" else "SHIZUKU: NO DETECTADO",
                    color = if (uiState.shizukuGranted) palette.accentGreen else palette.accentAmber,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                OutlinedButton(onClick = { viewModel.requestShizukuPermission() }) {
                    Text("Autorizar Shizuku", fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (uiState.captureActive) {
                            viewModel.stopExternalCapture()
                        } else {
                            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.captureActive) Color(0xFFFF3B30) else palette.accentCyan,
                        contentColor = Color.Black
                    )
                ) {
                    Text(
                        text = if (uiState.captureActive) "DETENER CAPTURA" else "CAPTURAR SONIDO GLOBAL",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                RotaryKnob(
                    label = "LIP-SYNC",
                    valueText = "${uiState.lipSyncMs.toInt()} ms",
                    normalizedValue = uiState.lipSyncMs / 200f,
                    onValueChange = { viewModel.updateLipSync(it * 200f) },
                    accentColor = palette.accentCyan,
                    textColor = palette.textPrimary,
                    knobSize = 48.dp
                )
            }
        }

        // 3. Local Media3 Player
        ControlCard(title = "REPRODUCTOR LOCAL (MEDIA3 FLOAT32)", palette = palette) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiState.currentTrackTitle,
                    color = palette.accentCyan,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) }) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Pistas", fontSize = 11.sp)
                }
            }

            val dur = uiState.durationMs.coerceAtLeast(1L)
            Slider(
                value = (uiState.currentPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac -> viewModel.seekLocal((frac * dur).toLong()) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = { viewModel.prevLocal() }) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Prev", tint = palette.textPrimary)
                }
                IconButton(onClick = {
                    if (uiState.isPlayingLocal) viewModel.pauseLocal() else viewModel.playLocal()
                }) {
                    Icon(
                        imageVector = if (uiState.isPlayingLocal) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = palette.accentGreen
                    )
                }
                IconButton(onClick = { viewModel.stopLocal() }) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = palette.accentAmber)
                }
                IconButton(onClick = { viewModel.nextLocal() }) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = palette.textPrimary)
                }
            }

            if (uiState.playlist.isNotEmpty()) {
                Text(
                    text = "LISTA DE REPRODUCCIÓN (${uiState.playlist.size})",
                    color = palette.textSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                uiState.playlist.forEachIndexed { idx, track ->
                    val active = idx == uiState.currentTrackIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) palette.accentCyan.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { viewModel.playTrackAt(idx) }
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "${idx + 1}. ${track.title}",
                            color = if (active) palette.accentCyan else palette.textPrimary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 4. Visual Sleep Mode
        ControlCard(title = "MODO REPOSO VISUAL (HELIO G99)", palette = palette) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (uiState.animationsEnabled) "ANIMACIONES RACK: ON (60 FPS)" else "ANIMACIONES RACK: PAUSADAS",
                    style = TextStyle(
                        color = palette.textPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum"
                    )
                )
                Switch(
                    checked = uiState.animationsEnabled,
                    onCheckedChange = { viewModel.toggleAnimations() }
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun ControlCard(
    title: String,
    palette: SkinPalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.chassisBottom)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            color = palette.accentCyan,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        content()
    }
}
