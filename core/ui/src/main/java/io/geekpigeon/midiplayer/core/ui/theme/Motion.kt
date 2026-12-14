// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.ui.theme

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.coroutines.cancellation.CancellationException

/**
 * Physics-based M3 Expressive motion scheme matching the official spring damping/stiffness tokens.
 * Material 3 1.4.0 stable keeps `androidx.compose.material3.MotionScheme` internal, so MIDIPigeon
 * provides this public token interface through [LocalExpressiveMotionScheme].
 */
@Immutable
interface ExpressiveMotionScheme {
    fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T>
    fun <T> fastSpatialSpec(): FiniteAnimationSpec<T>
    fun <T> slowSpatialSpec(): FiniteAnimationSpec<T>
    fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T>
    fun <T> fastEffectsSpec(): FiniteAnimationSpec<T>
    fun <T> slowEffectsSpec(): FiniteAnimationSpec<T>
}

object MidiPigeonMotionSchemes {

    fun expressive(): ExpressiveMotionScheme = object : ExpressiveMotionScheme {
        override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 0.8f, stiffness = 380f)

        override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 0.6f, stiffness = 800f)

        override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 0.8f, stiffness = 200f)

        override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 1600f)

        override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 3800f)

        override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 800f)
    }

    fun standard(): ExpressiveMotionScheme = object : ExpressiveMotionScheme {
        override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 0.9f, stiffness = 700f)

        override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 0.9f, stiffness = 1400f)

        override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 0.9f, stiffness = 300f)

        override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 1600f)

        override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 3800f)

        override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
            spring(dampingRatio = 1.0f, stiffness = 800f)
    }
}

val LocalExpressiveMotionScheme = staticCompositionLocalOf<ExpressiveMotionScheme> {
    MidiPigeonMotionSchemes.expressive()
}

/**
 * True when the user enabled Settings > Accessibility > Remove animations
 * (`ANIMATOR_DURATION_SCALE == 0f`). Motion recipes drop travel, bounce, rotation, and loops.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/** Semantic haptic feedback roles for expressive physical confirmation. */
enum class ExpressiveHaptic {
    Tick,
    Tap,
    Confirm,
    Reject,
    LongPress,
    Start,
    Stop,
}

fun View.expressiveHaptic(kind: ExpressiveHaptic) {
    val r = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val constant = when (kind) {
        ExpressiveHaptic.Tick -> HapticFeedbackConstants.CLOCK_TICK
        ExpressiveHaptic.Tap -> HapticFeedbackConstants.KEYBOARD_TAP
        ExpressiveHaptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
        ExpressiveHaptic.Confirm -> if (r) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        ExpressiveHaptic.Reject -> if (r) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        ExpressiveHaptic.Start -> if (r) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.KEYBOARD_TAP
        ExpressiveHaptic.Stop -> if (r) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.KEYBOARD_TAP
    }
    performHapticFeedback(constant)
}

@Composable
fun rememberHaptics(): (ExpressiveHaptic) -> Unit {
    val view = LocalView.current
    return remember(view) { { kind -> view.expressiveHaptic(kind) } }
}

/**
 * Short squash-and-settle spring pulse when [key] changes (never on initial composition).
 */
@Composable
fun Modifier.statePulse(key: Any?, squash: Float = 0.96f): Modifier {
    val scale = remember { Animatable(1f) }
    val spec = MidiPigeonThemeDefaults.motionScheme.defaultSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first.value) {
            first.value = false
            return@LaunchedEffect
        }
        if (reduced) return@LaunchedEffect
        scale.snapTo(squash)
        scale.animateTo(1f, spec)
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** One-shot icon micro-motion tied to meaning. */
enum class IconMotion {
    Wiggle,
    Flip,
    Spin,
}

/** Plays [motion] once each time [trigger] increments above 0. */
@Composable
fun Modifier.iconMotion(trigger: Int, motion: IconMotion): Modifier {
    val rotation = remember { Animatable(0f) }
    val fast = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec<Float>()
    val default = MidiPigeonThemeDefaults.motionScheme.defaultSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    LaunchedEffect(trigger) {
        if (trigger == 0 || reduced) return@LaunchedEffect
        rotation.snapTo(0f)
        when (motion) {
            IconMotion.Wiggle -> for (angle in listOf(-8f, 8f, -4f, 0f)) {
                rotation.animateTo(angle, tween(durationMillis = 65, easing = LinearEasing))
            }
            IconMotion.Flip -> rotation.animateTo(180f, fast)
            IconMotion.Spin -> rotation.animateTo(360f, default)
        }
        rotation.snapTo(0f)
    }
    return graphicsLayer { rotationZ = rotation.value }
}

private class RollDirection(var last: String, var dir: Int)

/**
 * Rolls changing digits individually up/down with right-to-left carry stagger.
 * Exposes a single clean string to TalkBack via [contentDescription].
 */
@Composable
fun DigitRoll(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    contentDescription: String = text,
    staggerMillis: Int = 28,
) {
    val holder = remember { RollDirection(text, 1) }
    val dir = remember(text) {
        val a = holder.last.filter { it.isDigit() || it == '-' }.toLongOrNull()
        val b = text.filter { it.isDigit() || it == '-' }.toLongOrNull()
        holder.dir = if (a == null || b == null || b >= a) 1 else -1
        holder.last = text
        holder.dir
    }
    val spatial = MidiPigeonThemeDefaults.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MidiPigeonThemeDefaults.motionScheme.defaultEffectsSpec<Float>()
    val reduced = rememberReducedMotion()
    Row(modifier.clearAndSetSemantics { this.contentDescription = contentDescription }) {
        text.forEachIndexed { index, char ->
            val fromRight = text.length - 1 - index
            key(fromRight) {
                AnimatedContent(
                    targetState = char,
                    transitionSpec = {
                        val delay = fromRight * staggerMillis
                        val transform = if (reduced) {
                            fadeIn(effects) togetherWith fadeOut(effects)
                        } else {
                            (slideInVertically(spatial) { h -> h * dir } + fadeIn(tween(90, delay))) togetherWith
                                (slideOutVertically(tween(180, delay, FastOutSlowInEasing)) { h -> -h * dir } +
                                    fadeOut(tween(120, delay)))
                        }
                        transform using SizeTransform(clip = true)
                    },
                    label = "digitRoll",
                ) { c ->
                    Text(
                        text = c.toString(),
                        style = style,
                        color = color,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Slow ambient 0..1 breathing wave for a single live indicator; stays 0 when animations are off. */
@Composable
fun rememberBreathing(enabled: Boolean = true, periodMillis: Int = 2600): Float {
    if (!enabled || rememberReducedMotion()) return 0f
    val transition = rememberInfiniteTransition(label = "breathing")
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(periodMillis / 2, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "breathing",
    )
    return value
}

/**
 * Predictive back progress (0..1) that springs back on cancel and triggers [onBack] on commit.
 */
@Composable
fun rememberPredictiveBackProgress(
    enabled: Boolean,
    onBack: () -> Unit,
): Animatable<Float, AnimationVector1D> {
    val progress = remember { Animatable(0f) }
    val springSpec = MidiPigeonThemeDefaults.motionScheme.fastSpatialSpec<Float>()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(enabled) { if (enabled) progress.snapTo(0f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event -> progress.snapTo(event.progress) }
            currentOnBack()
        } catch (_: CancellationException) {
            progress.animateTo(0f, springSpec)
        }
    }
    return progress
}

/** Gently shrinks, nudges, and rounds a full-screen panel during predictive back. */
fun Modifier.predictiveBack(progress: Float, cornerRadius: Dp = 28.dp): Modifier = graphicsLayer {
    val scale = 1f - 0.08f * progress
    scaleX = scale
    scaleY = scale
    translationX = 12.dp.toPx() * progress
    shape = RoundedCornerShape(lerp(0.dp, cornerRadius, progress))
    clip = progress > 0f
}
