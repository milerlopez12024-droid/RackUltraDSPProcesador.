package com.proaudio.rackultra.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proaudio.rackultra.dsp.RackSkin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class SkinPalette(
    val background: Color,
    val chassisTop: Color,
    val chassisBottom: Color,
    val border: Color,
    val accentCyan: Color,
    val accentPurple: Color,
    val accentAmber: Color,
    val accentGreen: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

fun paletteForSkin(skin: RackSkin): SkinPalette = when (skin) {
    RackSkin.STUDIO_DARK -> SkinPalette(
        background = Color(0xFF090C10),
        chassisTop = Color(0xFF1A2029),
        chassisBottom = Color(0xFF10141B),
        border = Color(0xFF2B3442),
        accentCyan = Color(0xFF00D4FF),
        accentPurple = Color(0xFF9E6BFF),
        accentAmber = Color(0xFFFFA726),
        accentGreen = Color(0xFF2EE67A),
        textPrimary = Color(0xFFE6EDF3),
        textSecondary = Color(0xFF8B949E)
    )
    RackSkin.PRO_DIGITAL -> SkinPalette(
        background = Color(0xFF070D14),
        chassisTop = Color(0xFF122030),
        chassisBottom = Color(0xFF0B141E),
        border = Color(0xFF1F3B57),
        accentCyan = Color(0xFF38BDF8),
        accentPurple = Color(0xFF818CF8),
        accentAmber = Color(0xFFFBBF24),
        accentGreen = Color(0xFF34D399),
        textPrimary = Color(0xFFF0F9FF),
        textSecondary = Color(0xFF7DD3FC)
    )
    RackSkin.ARCTIC_SILVER -> SkinPalette(
        background = Color(0xFF1C2128),
        chassisTop = Color(0xFFD8DEE9),
        chassisBottom = Color(0xFFB8C2CC),
        border = Color(0xFF7D8590),
        accentCyan = Color(0xFF0077B6),
        accentPurple = Color(0xFF6D28D9),
        accentAmber = Color(0xFFD97706),
        accentGreen = Color(0xFF059669),
        textPrimary = Color(0xFF111827),
        textSecondary = Color(0xFF374151)
    )
}

@Composable
fun RackUnitChassis(
    title: String,
    subtitle: String,
    isEnabled: Boolean,
    onToggleEnabled: () -> Unit,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    inVu: Float,
    outVu: Float,
    clipLed: Boolean,
    palette: SkinPalette,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val chassisBrush = Brush.verticalGradient(listOf(palette.chassisTop, palette.chassisBottom))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(chassisBrush)
            .border(1.dp, if (isEnabled) palette.accentCyan.copy(alpha = 0.55f) else palette.border, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    RackScrew()
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = title,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            color = palette.textSecondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MiniVuPair(inVu = inVu, outVu = outVu, clip = clipLed, accent = palette.accentGreen)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isEnabled) palette.accentCyan.copy(alpha = 0.2f) else Color.Black.copy(alpha = 0.3f))
                            .border(1.dp, if (isEnabled) palette.accentCyan else palette.border, RoundedCornerShape(6.dp))
                            .clickable { onToggleEnabled() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isEnabled) "ON" else "OFF",
                            color = if (isEnabled) palette.accentCyan else palette.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = "Fullscreen",
                            tint = palette.accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    RackScrew()
                }
            }

            content()
        }
    }
}

@Composable
private fun RackScrew() {
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(Color(0xFF4B5563))
            .border(1.dp, Color(0xFF1F2937), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(7.dp)
                .height(1.5.dp)
                .background(Color(0xFF111827))
        )
    }
}

@Composable
private fun MiniVuPair(inVu: Float, outVu: Float, clip: Boolean, accent: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Canvas(modifier = Modifier.width(12.dp).height(20.dp)) {
            val h1 = (size.height * inVu.coerceIn(0f, 1f))
            val h2 = (size.height * outVu.coerceIn(0f, 1f))
            drawRect(Color(0xFF0D1117), size = size)
            drawRect(
                color = accent,
                topLeft = Offset(1f, size.height - h1),
                size = Size(4f, h1)
            )
            drawRect(
                color = if (outVu > 0.9f) Color(0xFFFF3B30) else accent,
                topLeft = Offset(7f, size.height - h2),
                size = Size(4f, h2)
            )
        }
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (clip) Color(0xFFFF3B30) else Color(0xFF331111))
        )
    }
}

@Composable
fun RotaryKnob(
    label: String,
    valueText: String,
    normalizedValue: Float,
    onValueChange: (Float) -> Unit,
    accentColor: Color,
    textColor: Color,
    knobSize: Dp = 58.dp
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            color = textColor.copy(alpha = 0.78f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )

        Box(
            modifier = Modifier
                .size(knobSize)
                .pointerInput(normalizedValue) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val delta = (-dragAmount.y + dragAmount.x * 0.5f) / 180f
                        onValueChange((normalizedValue + delta).coerceIn(0f, 1f))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                val startAngle = 135f
                val sweepTotal = 270f

                // Outer LED track
                drawArc(
                    color = Color(0xFF262D38),
                    startAngle = startAngle,
                    sweepAngle = sweepTotal,
                    useCenter = false,
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accentColor,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * normalizedValue.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                )

                // Metallic knob body
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF343D4B), Color(0xFF14181F)),
                        center = center
                    ),
                    radius = radius * 0.72f,
                    center = center
                )

                // Indicator pointer line
                val angleRad = ((startAngle + sweepTotal * normalizedValue.coerceIn(0f, 1f)) * PI / 180.0).toFloat()
                val pStart = Offset(
                    center.x + cos(angleRad) * (radius * 0.25f),
                    center.y + sin(angleRad) * (radius * 0.25f)
                )
                val pEnd = Offset(
                    center.x + cos(angleRad) * (radius * 0.65f),
                    center.y + sin(angleRad) * (radius * 0.65f)
                )
                drawLine(
                    color = accentColor,
                    start = pStart,
                    end = pEnd,
                    strokeWidth = 3.5f,
                    cap = StrokeCap.Round
                )
            }
        }

        Text(
            text = valueText,
            style = TextStyle(
                color = accentColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DualSpectrumDisplay(
    fftBands: FloatArray,
    targetCurve: FloatArray,
    accentPrimary: Color,
    accentTarget: Color,
    height: Dp = 88.dp
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF06090D))
            .border(1.dp, Color(0xFF1F2A37), RoundedCornerShape(8.dp))
            .padding(4.dp)
    ) {
        val barCount = fftBands.size.coerceAtLeast(1)
        val barWidth = size.width / barCount
        for (i in 0 until barCount) {
            val v = fftBands[i].coerceIn(0f, 1f)
            val bh = v * size.height
            val color = when {
                i < barCount * 0.25f -> Color(0xFF2EE67A)
                i < barCount * 0.65f -> accentPrimary
                else -> accentTarget
            }
            drawRoundRect(
                color = color.copy(alpha = 0.78f),
                topLeft = Offset(i * barWidth + 1f, size.height - bh),
                size = Size((barWidth - 2f).coerceAtLeast(1f), bh),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }

        // Target curve overlay
        if (targetCurve.isNotEmpty()) {
            val path = Path()
            for (i in targetCurve.indices) {
                val x = (i.toFloat() / (targetCurve.size - 1).coerceAtLeast(1)) * size.width
                val y = size.height * (1f - targetCurve[i].coerceIn(0f, 1f))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = accentTarget, style = Stroke(width = 2.5f))
        }
    }
}

@Composable
fun WaveformScopeDisplay(
    samples: FloatArray,
    thresholdNormalized: Float,
    accentColor: Color,
    height: Dp = 74.dp
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF06090D))
            .border(1.dp, Color(0xFF1F2A37), RoundedCornerShape(8.dp))
    ) {
        val midY = size.height / 2f
        val threshY = midY * (1f - thresholdNormalized.coerceIn(0f, 1f))
        drawLine(
            color = Color(0xFFFFA726).copy(alpha = 0.6f),
            start = Offset(0f, threshY),
            end = Offset(size.width, threshY),
            strokeWidth = 1.5f
        )

        if (samples.isNotEmpty()) {
            val path = Path()
            for (i in samples.indices) {
                val x = (i.toFloat() / (samples.size - 1).coerceAtLeast(1)) * size.width
                val y = midY - samples[i].coerceIn(-1f, 1f) * (midY * 0.85f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = accentColor, style = Stroke(width = 2.5f))
        }
    }
}

@Composable
fun StereoPeakHoldMeter(
    leftVu: Float,
    rightVu: Float,
    leftPeakHold: Float,
    rightPeakHold: Float,
    dbfs: Float,
    clip: Boolean,
    palette: SkinPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "MASTER OUT L/R",
                color = palette.textSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = String.format("%.1f dBFS %s", dbfs, if (clip) "[CLIP]" else "[SAFE]"),
                style = TextStyle(
                    color = if (clip) Color(0xFFFF3B30) else palette.accentGreen,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                softWrap = false
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF06090D))
                .border(1.dp, palette.border, RoundedCornerShape(6.dp))
                .padding(4.dp)
        ) {
            val chHeight = (size.height - 4f) / 2f
            fun drawBar(y: Float, vu: Float, peak: Float) {
                val w = size.width * vu.coerceIn(0f, 1f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color(0xFF2EE67A), Color(0xFFFFB74D), Color(0xFFFF3B30))
                    ),
                    topLeft = Offset(0f, y),
                    size = Size(w, chHeight)
                )
                val px = size.width * peak.coerceIn(0f, 1f)
                drawLine(
                    color = Color.White,
                    start = Offset(px, y),
                    end = Offset(px, y + chHeight),
                    strokeWidth = 2.5f
                )
            }
            drawBar(0f, leftVu, leftPeakHold)
            drawBar(chHeight + 4f, rightVu, rightPeakHold)
        }
    }
}
