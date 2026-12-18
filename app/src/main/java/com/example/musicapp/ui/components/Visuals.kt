package com.example.musicapp.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.musicapp.model.VisualizerType
import com.example.musicapp.viewmodel.MusicViewModel
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun AuroraBackground(
    color1: Color,
    color2: Color,
    bounceScaleProvider: () -> Float,
    speedMultiplier: Float = 1f,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "aurora")
    val angleState = infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween((20000 / speedMultiplier).roundToInt().coerceAtLeast(1), easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "auroraAngle"
    )
    val breatheState = infiniteTransition.animateFloat(
        initialValue = 0.9f, targetValue = 1.1f,
        animationSpec = infiniteRepeatable(animation = tween(4000, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "auroraBreathe"
    )

    val colors1 = remember(color1) { listOf(color1.copy(alpha = 0.85f), Color.Transparent) }
    val colors2 = remember(color2) { listOf(color2.copy(alpha = 0.75f), Color.Transparent) }
    val colors3 = remember(color1, color2) { listOf(color1.copy(alpha = 0.5f), color2.copy(alpha = 0.5f), Color.Transparent) }
    val overlayColor = remember { Color.Black.copy(alpha = 0.2f) }

    Canvas(modifier = modifier.fillMaxSize().background(Color.Black)) {
        val w = size.width
        val h = size.height
        val centerX = w / 2f
        val centerY = h / 2f
        val radius = w * 0.9f * bounceScaleProvider() * breatheState.value
        val rad = Math.toRadians(angleState.value.toDouble())
        val cosVal = cos(rad).toFloat()
        val sinVal = sin(rad).toFloat()

        val offset1 = Offset(centerX + cosVal * w * 0.25f, centerY + sinVal * h * 0.15f)
        drawCircle(brush = Brush.radialGradient(colors = colors1, center = offset1, radius = radius), center = offset1, radius = radius)

        val offset2 = Offset(centerX - cosVal * w * 0.25f, centerY - sinVal * h * 0.15f + h * 0.2f)
        drawCircle(brush = Brush.radialGradient(colors = colors2, center = offset2, radius = radius * 0.9f), center = offset2, radius = radius * 0.9f)

        val offset3 = Offset(centerX, centerY + h * 0.2f)
        drawCircle(brush = Brush.radialGradient(colors = colors3, center = offset3, radius = radius * 1.1f), center = offset3, radius = radius * 1.1f)

        drawRect(color = overlayColor)
    }
}

@Composable
fun RealAudioVisualizer(viewModel: MusicViewModel, barColor: Color, modifier: Modifier = Modifier) {
    val frequencies by viewModel.visualizerData.collectAsState()
    val visualizerType by viewModel.visualizerType.collectAsState()
    val isMirrored by viewModel.isVisualizerMirrored.collectAsState() // Stav zrcadlení

    val brush = remember(barColor) { Brush.verticalGradient(0.0f to barColor.copy(alpha = 0.2f), 0.5f to barColor, 1.0f to barColor.copy(alpha = 0.2f)) }
    val reusablePath = remember { Path() }
    val waveBufferState = remember { arrayOf(FloatArray(40)) }

    Canvas(modifier = modifier) {
        if (frequencies.isEmpty()) return@Canvas

        val barCount = frequencies.size
        val centerY = size.height / 2f
        val centerX = size.width / 2f

        when (visualizerType) {
            VisualizerType.BARS -> {
                val halfWidth = size.width / 2f
                val totalSlotWidth = if (isMirrored) halfWidth / barCount else size.width / barCount
                val barWidth = totalSlotWidth * 0.65f
                val gap = totalSlotWidth * 0.35f

                frequencies.forEachIndexed { index, magnitude ->
                    val totalBarHeight = (magnitude * size.height * 2.5f).coerceAtMost(size.height * 0.95f).coerceAtLeast(8f)
                    val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)

                    if (isMirrored) {
                        val offsetFromCenter = (index * totalSlotWidth) + (gap / 2)
                        drawRoundRect(brush = brush, topLeft = Offset(x = centerX + offsetFromCenter, y = centerY - (totalBarHeight / 2f)), size = Size(width = barWidth, height = totalBarHeight), cornerRadius = cornerRadius)
                        drawRoundRect(brush = brush, topLeft = Offset(x = centerX - offsetFromCenter - barWidth, y = centerY - (totalBarHeight / 2f)), size = Size(width = barWidth, height = totalBarHeight), cornerRadius = cornerRadius)
                    } else {
                        val offsetX = (index * totalSlotWidth) + (gap / 2)
                        drawRoundRect(brush = brush, topLeft = Offset(x = offsetX, y = centerY - (totalBarHeight / 2f)), size = Size(width = barWidth, height = totalBarHeight), cornerRadius = cornerRadius)
                    }
                }
            }

            VisualizerType.CIRCLE -> {
                val radius = size.height / 4.5f
                val maxBarHeight = (size.height / 2f) - radius

                drawCircle(color = barColor.copy(alpha = 0.15f), radius = radius * 1.1f, center = Offset(centerX, centerY))
                drawCircle(color = barColor.copy(alpha = 0.4f), radius = radius, center = Offset(centerX, centerY), style = Stroke(width = 4f))

                for (i in 0 until barCount) {
                    val magnitude = frequencies[i]
                    val barHeight = (magnitude * maxBarHeight * 2.5f).coerceAtLeast(2f)

                    if (isMirrored) {
                        val angleRight = Math.toRadians((i * 180.0 / barCount) - 90.0)
                        val cosR = cos(angleRight).toFloat()
                        val sinR = sin(angleRight).toFloat()
                        val startX1 = centerX + cosR * radius
                        val startY1 = centerY + sinR * radius
                        val endX1 = centerX + cosR * (radius + barHeight)
                        val endY1 = centerY + sinR * (radius + barHeight)
                        drawLine(color = barColor, start = Offset(startX1, startY1), end = Offset(endX1, endY1), strokeWidth = 10f, cap = StrokeCap.Round)

                        if (i != 0) {
                            val angleLeft = Math.toRadians((-i * 180.0 / barCount) - 90.0)
                            val cosL = cos(angleLeft).toFloat()
                            val sinL = sin(angleLeft).toFloat()
                            val startX2 = centerX + cosL * radius
                            val startY2 = centerY + sinL * radius
                            val endX2 = centerX + cosL * (radius + barHeight)
                            val endY2 = centerY + sinL * (radius + barHeight)
                            drawLine(color = barColor, start = Offset(startX2, startY2), end = Offset(endX2, endY2), strokeWidth = 10f, cap = StrokeCap.Round)
                        }
                    } else {
                        val angle = Math.toRadians((i * 360.0 / barCount) - 90.0)
                        val cosA = cos(angle).toFloat()
                        val sinA = sin(angle).toFloat()
                        val startX = centerX + cosA * radius
                        val startY = centerY + sinA * radius
                        val endX = centerX + cosA * (radius + barHeight)
                        val endY = centerY + sinA * (radius + barHeight)
                        drawLine(color = barColor, start = Offset(startX, startY), end = Offset(endX, endY), strokeWidth = 10f, cap = StrokeCap.Round)
                    }
                }
            }

            VisualizerType.WAVE -> {
                reusablePath.reset()

                val requiredSize = if (isMirrored) barCount * 2 else barCount
                if (waveBufferState[0].size != requiredSize) {
                    waveBufferState[0] = FloatArray(requiredSize)
                }
                val fullWave = waveBufferState[0]
                if (isMirrored) {
                    for (i in 0 until barCount) fullWave[i] = frequencies[barCount - 1 - i]
                    for (i in 0 until barCount) fullWave[barCount + i] = frequencies[i]
                } else {
                    for (i in 0 until barCount) fullWave[i] = frequencies[i]
                }

                val stepX = size.width / (fullWave.size - 1).coerceAtLeast(1)
                val firstYOffset = (fullWave[0] * size.height * 1.5f).coerceAtMost(size.height / 2.2f)
                reusablePath.moveTo(0f, centerY - firstYOffset)

                for (i in 1 until fullWave.size) {
                    val x = i * stepX
                    val y = centerY - (fullWave[i] * size.height * 1.5f).coerceAtMost(size.height / 2.2f)

                    val prevX = (i - 1) * stepX
                    val prevY = centerY - (fullWave[i - 1] * size.height * 1.5f).coerceAtMost(size.height / 2.2f)

                    val midX = (prevX + x) / 2
                    val midY = (prevY + y) / 2

                    reusablePath.quadraticBezierTo(prevX, prevY, midX, midY)

                    if (i == fullWave.size - 1) reusablePath.lineTo(x, y)
                }

                drawPath(reusablePath, color = barColor.copy(alpha = 0.3f), style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(reusablePath, color = barColor, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            VisualizerType.DOTS -> {
                val totalSlotWidth = if (isMirrored) (size.width / 2f) / barCount else size.width / barCount
                val dotRadius = totalSlotWidth * 0.4f
                val gap = totalSlotWidth * 0.2f

                drawLine(color = barColor.copy(alpha = 0.2f), start = Offset(0f, centerY), end = Offset(size.width, centerY), strokeWidth = 2f)

                frequencies.forEachIndexed { index, magnitude ->
                    val heightFromCenter = (magnitude * size.height * 2.5f).coerceAtMost(size.height / 2.2f).coerceAtLeast(dotRadius * 2)

                    if (isMirrored) {
                        val offsetFromCenter = (index * totalSlotWidth) + (gap / 2) + dotRadius
                        drawCircle(color = barColor, radius = dotRadius, center = Offset(centerX + offsetFromCenter, centerY - heightFromCenter))
                        drawCircle(color = barColor, radius = dotRadius, center = Offset(centerX - offsetFromCenter, centerY - heightFromCenter))
                        drawCircle(color = barColor.copy(alpha = 0.5f), radius = dotRadius, center = Offset(centerX + offsetFromCenter, centerY + heightFromCenter))
                        drawCircle(color = barColor.copy(alpha = 0.5f), radius = dotRadius, center = Offset(centerX - offsetFromCenter, centerY + heightFromCenter))
                    } else {
                        val offsetX = (index * totalSlotWidth) + (gap / 2) + dotRadius
                        drawCircle(color = barColor, radius = dotRadius, center = Offset(offsetX, centerY - heightFromCenter))
                        drawCircle(color = barColor.copy(alpha = 0.5f), radius = dotRadius, center = Offset(offsetX, centerY + heightFromCenter))
                    }
                }
            }

            VisualizerType.MIRROR -> {
                val totalHeight = size.height * 0.8f
                val slotHeight = totalHeight / barCount
                val barHeight = slotHeight * 0.6f
                val gap = slotHeight * 0.4f
                val startY = centerY - totalHeight / 2f

                if (isMirrored) {
                    drawLine(color = barColor.copy(alpha = 0.3f), start = Offset(centerX, startY), end = Offset(centerX, startY + totalHeight), strokeWidth = 4f)
                }

                frequencies.forEachIndexed { index, magnitude ->
                    val y = startY + (index * slotHeight) + (gap / 2)
                    val cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f)

                    if (isMirrored) {
                        val w = (magnitude * size.width / 2f).coerceAtLeast(4f)
                        drawRoundRect(color = barColor, topLeft = Offset(centerX, y), size = Size(w, barHeight), cornerRadius = cornerRadius)
                        drawRoundRect(color = barColor, topLeft = Offset(centerX - w, y), size = Size(w, barHeight), cornerRadius = cornerRadius)
                    } else {
                        val w = (magnitude * size.width * 0.9f).coerceAtLeast(4f)
                        drawRoundRect(color = barColor, topLeft = Offset(0f, y), size = Size(w, barHeight), cornerRadius = cornerRadius)
                    }
                }
            }

            VisualizerType.STAR -> {
                reusablePath.reset()
                val baseRadius = size.height / 5f
                val maxSpike = (size.height / 2.2f) - baseRadius
                val points = if (isMirrored) barCount * 2 else barCount
                val angleStep = Math.PI * 2 / points

                drawCircle(color = barColor.copy(alpha = 0.1f), radius = baseRadius, center = Offset(centerX, centerY))

                for (i in 0 until points) {
                    val freqIndex = if (isMirrored) {
                        if (i < barCount) barCount - 1 - i else i - barCount
                    } else i

                    val mag = frequencies[freqIndex]
                    val r = baseRadius + (mag * maxSpike * 2.5f).coerceAtLeast(0f)
                    val angle = i * angleStep - Math.PI / 2

                    val x = centerX + (cos(angle) * r).toFloat()
                    val y = centerY + (sin(angle) * r).toFloat()

                    if (i == 0) reusablePath.moveTo(x, y)
                    else reusablePath.lineTo(x, y)
                }
                reusablePath.close()

                drawPath(reusablePath, color = barColor.copy(alpha = 0.2f))
                drawPath(reusablePath, color = barColor, style = Stroke(width = 6f, join = StrokeJoin.Round))
            }
        }
    }
}