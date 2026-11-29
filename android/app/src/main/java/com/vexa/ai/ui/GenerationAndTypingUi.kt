package com.vexa.ai.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

class GenerationController(
    private val scope: CoroutineScope,
    private val onStateChange: (Boolean) -> Unit
) {
    private var currentJob: Job? = null

    fun isRunning(): Boolean = currentJob?.isActive == true

    fun startTask(block: suspend () -> Unit) {
        val previousJob = currentJob
        currentJob = scope.launch {
            try {
                if (previousJob?.isActive == true) {
                    previousJob.cancelAndJoin()
                }
                onStateChange(true)
                block()
            } catch (_: CancellationException) {
            } finally {
                if (coroutineContext[Job] == currentJob) {
                    currentJob = null
                    onStateChange(false)
                }
            }
        }
    }

    fun stopOnly() {
        val jobToStop = currentJob
        currentJob = null
        onStateChange(false)
        scope.launch {
            try {
                jobToStop?.cancelAndJoin()
            } catch (_: CancellationException) {
            }
        }
    }
}

@Composable
fun SendOrPauseButton(
    isGenerating: Boolean,
    onSendClick: () -> Unit,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = { if (isGenerating) onPauseClick() else onSendClick() },
        modifier = modifier
    ) {
        Icon(
            imageVector = if (isGenerating) Icons.Default.Pause else Icons.Default.Send,
            contentDescription = if (isGenerating) "توقف عملیات" else "ارسال"
        )
    }
}

@Composable
fun ProThinkingAnimationBubble(
    statusLabel: String = "در حال پردازش...",
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pro_thinking")

    val shimmerProgress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer"
    )

    val dotOffsets = (0..2).map { index ->
        val delay = index * 180
        transition.animateFloat(
            initialValue = 0f,
            targetValue = -1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, delayMillis = delay, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_wave_$index"
        )
    }

    val bubbleShape = RoundedCornerShape(18.dp)
    val baseSurface = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    val highlightSurface = accentColor.copy(alpha = 0.14f)

    Box(
        modifier = modifier
            .clip(bubbleShape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(baseSurface, highlightSurface, baseSurface),
                    start = Offset(shimmerProgress * 500f, 0f),
                    end = Offset((shimmerProgress + 0.6f) * 500f, 180f)
                )
            )
            .border(
                width = 1.dp,
                color = accentColor.copy(alpha = 0.25f),
                shape = bubbleShape
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                dotOffsets.forEach { waveState ->
                    val factor = -waveState.value
                    val yOffsetPx = (-7f * factor).roundToInt()
                    val scaleVal = 0.85f + (0.35f * factor)
                    val alphaVal = 0.45f + (0.55f * factor)

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(0, yOffsetPx) }
                            .scale(scaleVal)
                            .alpha(alphaVal)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(accentColor, accentColor.copy(alpha = 0.65f))
                                )
                            )
                    )
                }
            }

            if (statusLabel.isNotBlank()) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = statusLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
