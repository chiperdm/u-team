package com.uorg.team.ui.motion

import android.content.Context
import android.provider.Settings
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * U-Team Production Motion Tokens for Jetpack Compose
 */
object MotionTokens {
    // Tactile micro-interactions (buttons, chips, toggles)
    val SpringSnappy = spring<Float>(
        dampingRatio = Spring.DampingRatioLowBouncy, // 0.75f
        stiffness = 450f
    )

    // Entrances and modal sheets
    val SpringSheet = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy, // 0.85f
        stiffness = 320f
    )

    // Bouncy playful components
    val SpringBouncy = spring<Float>(
        dampingRatio = 0.54f,
        stiffness = 280f
    )

    // Critically damped (zero overshoot)
    val SpringSmooth = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy, // 1.0f
        stiffness = 350f
    )
}

/**
 * Velocity-preserving interactive fling surface.
 * Inherits touch momentum on release without visual snapping or dead-stops.
 */
@Composable
fun InteractiveFlingSurface(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .pointerInput(Unit) {
                coroutineScope {
                    while (true) {
                        val pointerId = awaitPointerEventScope { awaitFirstDown().id }
                        offsetX.stop() // Immediately freeze current motion without reset

                        val velocityTracker = VelocityTracker()

                        awaitPointerEventScope {
                            horizontalDrag(pointerId) { change ->
                                val dragDelta = change.positionChange().x
                                launch {
                                    val current = offsetX.value
                                    // Elastic resistance past boundary limit
                                    val resistedDelta = if (abs(current) > 350f) dragDelta * 0.35f else dragDelta
                                    offsetX.snapTo(current + resistedDelta)
                                }
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                            }
                        }

                        val velocity = velocityTracker.calculateVelocity().x
                        val dismissThreshold = 300f

                        launch {
                            if (abs(offsetX.value) > dismissThreshold || abs(velocity) > 1000f) {
                                val targetX = if (velocity >= 0 && offsetX.value >= 0) 1200f else -1200f
                                offsetX.animateTo(
                                    targetValue = targetX,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    initialVelocity = velocity
                                )
                                onDismiss()
                            } else {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    ),
                                    initialVelocity = velocity
                                )
                            }
                        }
                    }
                }
            }
    ) {
        content()
    }
}

/**
 * Predictive Back Gesture Container (Android 14+).
 * Smoothly scales and rounds corners as user swipes from the edge.
 */
@Composable
fun PredictiveBackContainer(
    onBackConfirmed: () -> Unit,
    content: @Composable () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val swipeEdge = remember { mutableIntStateOf(0) }

    PredictiveBackHandler { backEventStream ->
        try {
            backEventStream.collect { backEvent ->
                swipeEdge.intValue = backEvent.swipeEdge
                progress.snapTo(backEvent.progress)
            }
            onBackConfirmed()
        } catch (e: CancellationException) {
            coroutineScope.launch {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = MotionTokens.SpringSnappy
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress.value
                val scale = 1f - (p * 0.08f)
                scaleX = scale
                scaleY = scale
                val sign = if (swipeEdge.intValue == BackEventCompat.EDGE_LEFT) 1 else -1
                translationX = (sign * p * 60f) * density
                shape = RoundedCornerShape((p * 28f).dp)
                clip = p > 0.01f
                alpha = 1f - (p * 0.15f)
            }
    ) {
        content()
    }
}

/**
 * Checks system-level accessibility settings for reduced motion.
 */
@Composable
fun rememberIsReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val resolver = context.contentResolver
        val durationScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        durationScale == 0f
    }
}
