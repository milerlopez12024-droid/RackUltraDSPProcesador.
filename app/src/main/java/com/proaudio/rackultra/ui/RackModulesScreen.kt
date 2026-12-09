package com.proaudio.rackultra.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proaudio.rackultra.dsp.DspParameters
import com.proaudio.rackultra.dsp.RackModuleId

@Composable
fun RackModulesScreen(
    uiState: RackUiState,
    palette: SkinPalette,
    isLandscape: Boolean,
    onUpdateParams: ((DspParameters) -> DspParameters) -> Unit,
    onToggleFullscreen: (RackModuleId?) -> Unit
) {
    val activeFullscreen = uiState.fullscreenModule ?: if (isLandscape) RackModuleId.AUTO_EQ else null

    if (activeFullscreen != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RenderSingleModule(
                moduleId = activeFullscreen,
                uiState = uiState,
                palette = palette,
                isFullscreen = true,
                onUpdateParams = onUpdateParams,
                onToggleFullscreen = { onToggleFullscreen(null) }
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RackModuleId.entries.forEach { moduleId ->
            RenderSingleModule(
                moduleId = moduleId,
                uiState = uiState,
                palette = palette,
                isFullscreen = false,
                onUpdateParams = onUpdateParams,
                onToggleFullscreen = { onToggleFullscreen(moduleId) }
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun RenderSingleModule(
    moduleId: RackModuleId,
    uiState: RackUiState,
    palette: SkinPalette,
    isFullscreen: Boolean,
    onUpdateParams: ((DspParameters) -> DspParameters) -> Unit,
    onToggleFullscreen: () -> Unit
) {
    val p = uiState.params
    val t = uiState.telemetry
    val knobSize = if (isFullscreen) 74.dp else 56.dp
    val scopeHeight = if (isFullscreen) 170.dp else 84.dp

    when (moduleId) {
        RackModuleId.AGC -> {
            RackUnitChassis(
                title = "1. AUTO-AGC LEVELER",
                subtitle = "DUAL-WINDOW RMS + LUFS",
                isEnabled = p.agcEnabled,
                onToggleEnabled = { onUpdateParams { it.copy(agcEnabled = !it.agcEnabled) } },
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                inVu = t.agcInputVu,
                outVu = t.agcOutputVu,
                clipLed = t.agcClip,
                palette = palette
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "TARGET",
                        valueText = "${p.agcTargetLufs.toInt()} LUFS",
                        normalizedValue = (p.agcTargetLufs + 18f) / 12f,
                        onValueChange = { n -> onUpdateParams { it.copy(agcTargetLufs = -18f + n * 12f) } },
                        accentColor = palette.accentCyan,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "SPEED",
                        valueText = "${(p.agcSpeed * 100).toInt()}%",
                        normalizedValue = p.agcSpeed,
                        onValueChange = { n -> onUpdateParams { it.copy(agcSpeed = n) } },
                        accentColor = palette.accentCyan,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "MAX GAIN",
                        valueText = "+${p.agcMaxRangeDb.toInt()} dB",
                        normalizedValue = (p.agcMaxRangeDb - 3f) / 15f,
                        onValueChange = { n -> onUpdateParams { it.copy(agcMaxRangeDb = 3f + n * 15f) } },
                        accentColor = palette.accentGreen,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                }
                Text(
                    text = String.format("CORRECCIÓN ACTIVA: %+.1f dB", t.agcCorrectionDb),
                    style = TextStyle(
                        color = palette.accentAmber,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }

        RackModuleId.AUTO_EQ -> {
            RackUnitChassis(
                title = "2. AI AUTO-EQ + 4096 FFT",
                subtitle = "SPECTRAL ANALYZER & PARAMETRIC",
                isEnabled = p.eqEnabled,
                onToggleEnabled = { onUpdateParams { it.copy(eqEnabled = !it.eqEnabled) } },
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                inVu = t.eqInputVu,
                outVu = t.eqOutputVu,
                clipLed = t.eqClip,
                palette = palette
            ) {
                DualSpectrumDisplay(
                    fftBands = t.fftSpectrum,
                    targetCurve = t.eqTargetCurve,
                    accentPrimary = palette.accentCyan,
                    accentTarget = palette.accentPurple,
                    height = scopeHeight
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = p.eqFreezeCurve,
                        onClick = { onUpdateParams { it.copy(eqFreezeCurve = !it.eqFreezeCurve) } },
                        label = { Text(if (p.eqFreezeCurve) "CURVE FROZEN" else "FREEZE CURVE", fontSize = 10.sp) }
                    )
                    Text(
                        text = "AI INTENSITY: ${(p.eqAiIntensity * 100).toInt()}%",
                        style = TextStyle(
                            color = palette.accentPurple,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "SUB 60Hz",
                        valueText = String.format("%+.1f dB", p.eqSubTrimDb),
                        normalizedValue = (p.eqSubTrimDb + 6f) / 12f,
                        onValueChange = { n -> onUpdateParams { it.copy(eqSubTrimDb = -6f + n * 12f) } },
                        accentColor = palette.accentCyan,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "WARMTH",
                        valueText = String.format("%+.1f dB", p.eqWarmthDb),
                        normalizedValue = (p.eqWarmthDb + 6f) / 12f,
                        onValueChange = { n -> onUpdateParams { it.copy(eqWarmthDb = -6f + n * 12f) } },
                        accentColor = palette.accentPurple,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "CLARITY",
                        valueText = String.format("%+.1f dB", p.eqClarityDb),
                        normalizedValue = (p.eqClarityDb + 6f) / 12f,
                        onValueChange = { n -> onUpdateParams { it.copy(eqClarityDb = -6f + n * 12f) } },
                        accentColor = palette.accentCyan,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "AIR 12k",
                        valueText = String.format("%+.1f dB", p.eqAirDb),
                        normalizedValue = (p.eqAirDb + 6f) / 12f,
                        onValueChange = { n -> onUpdateParams { it.copy(eqAirDb = -6f + n * 12f) } },
                        accentColor = palette.accentPurple,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                }
            }
        }

        RackModuleId.SUBSONIC -> {
            RackUnitChassis(
                title = "3. SUB-HARMONIC PFM",
                subtitle = "18-65Hz SUB SYNTH & 24dB/OCT HPF",
                isEnabled = p.subEnabled,
                onToggleEnabled = { onUpdateParams { it.copy(subEnabled = !it.subEnabled) } },
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                inVu = t.subInputVu,
                outVu = t.subOutputVu,
                clipLed = t.subClip,
                palette = palette
            ) {
                DualSpectrumDisplay(
                    fftBands = t.subSpectrum,
                    targetCurve = floatArrayOf(),
                    accentPrimary = palette.accentAmber,
                    accentTarget = palette.accentCyan,
                    height = if (isFullscreen) 130.dp else 56.dp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "SUB LEVEL",
                        valueText = String.format("%+.1f dB", p.subLevelDb),
                        normalizedValue = (p.subLevelDb + 12f) / 27f,
                        onValueChange = { n -> onUpdateParams { it.copy(subLevelDb = -12f + n * 27f) } },
                        accentColor = palette.accentAmber,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "SWEEP",
                        valueText = "${p.subSweepHz.toInt()} Hz",
                        normalizedValue = (p.subSweepHz - 25f) / 35f,
                        onValueChange = { n -> onUpdateParams { it.copy(subSweepHz = 25f + n * 35f) } },
                        accentColor = palette.accentCyan,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "PHASE",
                        valueText = "${p.subPhaseDeg.toInt()}°",
                        normalizedValue = p.subPhaseDeg / 180f,
                        onValueChange = { n -> onUpdateParams { it.copy(subPhaseDeg = n * 180f) } },
                        accentColor = palette.accentPurple,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "HPF 24dB",
                        valueText = "${p.subsonicHpfHz.toInt()} Hz",
                        normalizedValue = (p.subsonicHpfHz - 18f) / 17f,
                        onValueChange = { n -> onUpdateParams { it.copy(subsonicHpfHz = 18f + n * 17f) } },
                        accentColor = palette.accentGreen,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                }
            }
        }

        RackModuleId.COMPRESSOR -> {
            RackUnitChassis(
                title = "4. AI SMART COMPRESSOR",
                subtitle = "ADAPTIVE TRANSIENT DYNAMICS",
                isEnabled = p.compEnabled,
                onToggleEnabled = { onUpdateParams { it.copy(compEnabled = !it.compEnabled) } },
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                inVu = t.compInputVu,
                outVu = t.compOutputVu,
                clipLed = t.compClip,
                palette = palette
            ) {
                WaveformScopeDisplay(
                    samples = t.compWaveform,
                    thresholdNormalized = (p.compThresholdDb + 36f) / 36f,
                    accentColor = palette.accentCyan,
                    height = if (isFullscreen) 140.dp else 68.dp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = p.compAutoAi,
                        onClick = { onUpdateParams { it.copy(compAutoAi = !it.compAutoAi) } },
                        label = { Text(if (p.compAutoAi) "AUTO-IA: ON" else "MANUAL ATT/REL", fontSize = 10.sp) }
                    )
                    Text(
                        text = String.format("GAIN REDUCTION: -%.1f dB", t.compGainReductionDb),
                        style = TextStyle(
                            color = palette.accentAmber,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RotaryKnob(
                        label = "THRESH",
                        valueText = "${p.compThresholdDb.toInt()} dB",
                        normalizedValue = (p.compThresholdDb + 36f) / 36f,
                        onValueChange = { n -> onUpdateParams { it.copy(compThresholdDb = -36f + n * 36f) } },
                        accentColor = palette.accentCyan,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "RATIO",
                        valueText = String.format("%.1f:1", p.compRatio),
                        normalizedValue = (p.compRatio - 1f) / 11f,
                        onValueChange = { n -> onUpdateParams { it.copy(compRatio = 1f + n * 11f) } },
                        accentColor = palette.accentPurple,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                    RotaryKnob(
                        label = "MAKEUP",
                        valueText = String.format("+%.1f dB", p.compMakeupDb),
                        normalizedValue = p.compMakeupDb / 12f,
                        onValueChange = { n -> onUpdateParams { it.copy(compMakeupDb = n * 12f) } },
                        accentColor = palette.accentGreen,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                }
            }
        }

        RackModuleId.LIMITER -> {
            RackUnitChassis(
                title = "5. BRICKWALL LIMITER",
                subtitle = "LOOKAHEAD TRUE-PEAK -0.3 dBFS",
                isEnabled = p.limiterEnabled,
                onToggleEnabled = { onUpdateParams { it.copy(limiterEnabled = !it.limiterEnabled) } },
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                inVu = t.finalLeftVu,
                outVu = t.finalRightVu,
                clipLed = t.finalClip,
                palette = palette
            ) {
                StereoPeakHoldMeter(
                    leftVu = t.finalLeftVu,
                    rightVu = t.finalRightVu,
                    leftPeakHold = t.finalLeftPeakHold,
                    rightPeakHold = t.finalRightPeakHold,
                    dbfs = t.finalDbfs,
                    clip = t.finalClip,
                    palette = palette
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    RotaryKnob(
                        label = "CEILING",
                        valueText = String.format("%.1f dBFS", p.limiterCeilingDbfs),
                        normalizedValue = (p.limiterCeilingDbfs + 3f) / 2.9f,
                        onValueChange = { n -> onUpdateParams { it.copy(limiterCeilingDbfs = -3f + n * 2.9f) } },
                        accentColor = palette.accentGreen,
                        textColor = palette.textPrimary,
                        knobSize = knobSize
                    )
                }
            }
        }
    }
}
