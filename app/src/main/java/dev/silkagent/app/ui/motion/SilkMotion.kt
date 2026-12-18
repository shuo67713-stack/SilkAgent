package dev.silkagent.app.ui.motion

import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.silkagent.app.core.model.MotionMode
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Native 120Hz Jetpack Compose port of the MO spring-physics motion engine.
 *
 * Physics constants match the reference spring specification:
 * - Three spring presets:
 *   - SNAP (k=420, c=30): decisive panel / drawer / page / card entry (~0.8% micro-bounce)
 *   - POP  (k=520, c=26): playful popup / tick / toast / zoom entry (~3.6% bounce)
 *   - SOFT (k=320, c=36): critically-damped zero-overshoot rise / pane / staggered items
 * - Overshoot scaled by BOUNCE = 0.4f (snappy without jitter)
 * - Global tempo scaling: SPEED = 1.1f, TEMPO = 1.6f / SPEED, K = 1f / SPEED
 * - Crisp non-bouncing exits using accelerate-out cubic-bezier(0.4, 0, 1, 1)
 */
object SilkMotion {
    const val SPEED: Float = 1.1f
    const val BOUNCE: Float = 0.4f
    const val TEMPO: Float = 1.6f / SPEED
    const val K: Float = 1f / SPEED

    val ExitEasing: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    val SheetInEasing: Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    val SheetOutEasing: Easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)
    val ToolbarEasing: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    enum class SpringPreset(val stiffness: Float, val damping: Float) {
        SNAP(420f, 30f),
        POP(520f, 26f),
        SOFT(320f, 36f),
    }

    data class SpringCurve(
        val points: FloatArray,
        val durationMs: Int,
    ) : Easing {
        override fun transform(fraction: Float): Float {
            if (fraction <= 0f) return 0f
            if (fraction >= 1f) return 1f
            val n = points.size - 1
            if (n <= 0) return fraction
            val scaled = fraction * n
            val idx = scaled.toInt().coerceIn(0, n - 1)
            val rem = scaled - idx
            val a = points[idx]
            val b = points[idx + 1]
            return a + (b - a) * rem
        }
    }

    private val curves: Map<SpringPreset, SpringCurve> = SpringPreset.entries.associateWith { preset ->
        computeSpringCurve(preset.stiffness, preset.damping)
    }

    internal fun computeSpringCurve(
        stiffness: Float,
        damping: Float,
        bounce: Float = BOUNCE,
        tempo: Float = TEMPO,
    ): SpringCurve {
        val dt = 1f / 240f
        val samples = ArrayList<Float>(96)
        samples.add(0f)
        var x = 0f
        var v = 0f
        var t = 0f
        var nextSample = 1f / 60f
        var stillFrames = 0

        while (t < 2f) {
            v += (stiffness * (1f - x) - damping * v) * dt
            x += v * dt
            t += dt
            if (t >= nextSample) {
                samples.add(x)
                nextSample += 1f / 60f
            }
            stillFrames = if (abs(1f - x) < 0.002f && abs(v) < 0.02f) stillFrames + 1 else 0
            if (stillFrames > 8) break
        }
        samples.add(1f)

        val pts = FloatArray(samples.size) { i ->
            val raw = samples[i]
            if (raw > 1f) 1f + (raw - 1f) * bounce else raw
        }
        val durationMs = ((pts.size - 1) * 1000f / 60f * tempo).roundToInt().coerceAtLeast(120)
        return SpringCurve(points = pts, durationMs = durationMs)
    }

    fun curve(preset: SpringPreset): SpringCurve = curves.getValue(preset)

    fun scaledMs(baseMs: Int): Int = (baseMs * K).roundToInt().coerceAtLeast(1)

    fun <T> springTween(preset: SpringPreset, delayMs: Int = 0) =
        tween<T>(
            durationMillis = curve(preset).durationMs,
            delayMillis = if (delayMs > 0) scaledMs(delayMs) else 0,
            easing = curve(preset),
        )

    // --- Modal / Settings transitions ---

    fun settingsBackdropEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return fadeIn(tween(scaledMs(180), easing = FastOutSlowInEasing))
    }

    fun settingsBackdropExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return fadeOut(tween(scaledMs(170), easing = ExitEasing))
    }

    /** Wide-screen settings modal: gentle in-place scale+fade (0.97 -> 1.0), ultra-crisp 91ms exit to avoid text overlap. */
    fun settingsSheetWideEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        val dur = scaledMs(200)
        return fadeIn(tween(dur, easing = SheetInEasing)) +
            scaleIn(initialScale = 0.97f, animationSpec = tween(dur, easing = SheetInEasing))
    }

    fun settingsSheetWideExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        val dur = scaledMs(100)
        return fadeOut(tween(dur, easing = SheetOutEasing)) +
            scaleOut(targetScale = 0.97f, animationSpec = tween(dur, easing = SheetOutEasing))
    }

    /** Narrow-screen settings modal: mo-page SNAP spring slide from right, crisp 155ms slide-out. */
    fun settingsSheetNarrowEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return slideInHorizontally(animationSpec = springTween(SpringPreset.SNAP)) { it }
    }

    fun settingsSheetNarrowExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return slideOutHorizontally(animationSpec = tween(scaledMs(170), easing = ExitEasing)) { it }
    }

    // --- Sidebar / Drawer transitions ---

    fun drawerEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return slideInHorizontally(animationSpec = springTween(SpringPreset.SNAP)) { -it } +
            fadeIn(tween(scaledMs(180), easing = FastOutSlowInEasing))
    }

    fun drawerExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return slideOutHorizontally(animationSpec = tween(scaledMs(170), easing = ExitEasing)) { -it } +
            fadeOut(tween(scaledMs(150), easing = ExitEasing))
    }

    // --- In-pane category / tab switching (mo-pane / mo-pane-back) ---

    fun paneContentTransform(enabled: Boolean, forward: Boolean = true): ContentTransform {
        if (!enabled) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        val sign = if (forward) 1 else -1
        val enter = slideInHorizontally(animationSpec = springTween(SpringPreset.SOFT)) { (it * 0.045f * sign).roundToInt() } +
            fadeIn(tween(scaledMs(220), easing = SheetInEasing))
        val exit = slideOutHorizontally(animationSpec = tween(scaledMs(130), easing = ExitEasing)) { (-it * 0.025f * sign).roundToInt() } +
            fadeOut(tween(scaledMs(120), easing = ExitEasing))
        return enter togetherWith exit
    }

    // --- Floating Toast (mo-toast) ---

    fun toastEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return slideInVertically(animationSpec = springTween(SpringPreset.POP)) { it / 2 } +
            scaleIn(initialScale = 0.94f, animationSpec = springTween(SpringPreset.POP)) +
            fadeIn(tween(scaledMs(140), easing = FastOutSlowInEasing))
    }

    fun toastExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return fadeOut(tween(scaledMs(140), easing = ExitEasing)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(scaledMs(140), easing = ExitEasing))
    }

    // --- Pop / Zoom small surfaces ---

    fun popEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return scaleIn(initialScale = 0.88f, animationSpec = springTween(SpringPreset.POP)) +
            fadeIn(tween(scaledMs(150), easing = FastOutSlowInEasing))
    }

    fun popExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return scaleOut(targetScale = 0.95f, animationSpec = tween(scaledMs(120), easing = ExitEasing)) +
            fadeOut(tween(scaledMs(120), easing = ExitEasing))
    }
}

val LocalSilkMotionEnabled = staticCompositionLocalOf { true }

@Composable
fun ProvideSilkMotion(
    mode: MotionMode,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemAnimEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
    val enabled = when (mode) {
        MotionMode.ON -> true
        MotionMode.OFF -> false
        MotionMode.AUTO -> systemAnimEnabled
    }
    CompositionLocalProvider(LocalSilkMotionEnabled provides enabled, content = content)
}

/**
 * Staggered `mo-rise` (SOFT spring) entrance for messages, bento cards, and list rows.
 * Plays once per key so scrolling/recomposition never replays already-settled items.
 */
fun Modifier.moRiseIn(
    key: Any = Unit,
    staggerIndex: Int = 0,
    offsetDp: Dp = 12.dp,
    staggerStepMs: Int = 28,
    preset: SilkMotion.SpringPreset = SilkMotion.SpringPreset.SOFT,
): Modifier = composed {
    val enabled = LocalSilkMotionEnabled.current
    if (!enabled) return@composed this

    val density = LocalDensity.current
    val offsetPx = with(density) { offsetDp.toPx() }
    val progress = remember(key) { Animatable(0f) }

    LaunchedEffect(key) {
        val delayMs = SilkMotion.scaledMs((staggerIndex.coerceAtMost(10)) * staggerStepMs)
        if (delayMs > 0) delay(delayMs.toLong())
        val curve = SilkMotion.curve(preset)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = curve.durationMs, easing = curve),
        )
    }

    this.graphicsLayer {
        val p = progress.value
        alpha = (p * 1.45f).coerceIn(0f, 1f)
        translationY = offsetPx * (1f - p)
    }
}

/**
 * `mo-tick` POP spring bounce (scale 0.6 -> 1.0) triggered whenever [trigger] increments.
 */
fun Modifier.moTickBounce(trigger: Int): Modifier = composed {
    val enabled = LocalSilkMotionEnabled.current
    if (!enabled) return@composed this

    val scale = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            scale.snapTo(0.64f)
            val curve = SilkMotion.curve(SilkMotion.SpringPreset.POP)
            scale.animateTo(1f, animationSpec = tween(curve.durationMs, easing = curve))
        }
    }
    this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Subtle tactile press compression with POP spring rebound.
 */
fun Modifier.moPressScale(pressedScale: Float = 0.972f): Modifier = composed {
    val enabled = LocalSilkMotionEnabled.current
    if (!enabled) return@composed this

    var pressed by remember { mutableStateOf(false) }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(pressed) {
        if (pressed) {
            scale.animateTo(pressedScale, animationSpec = tween(75, easing = FastOutSlowInEasing))
        } else {
            val curve = SilkMotion.curve(SilkMotion.SpringPreset.POP)
            scale.animateTo(1f, animationSpec = tween(curve.durationMs, easing = curve))
        }
    }

    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
        }
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
}

/**
 * `mo-ring` completion flash: draws a crisp 1.5dp inset accent ring that peaks at 20% and fades cleanly.
 */
fun Modifier.moRingPulse(
    trigger: Int,
    color: Color,
    cornerRadius: Dp = 14.dp,
): Modifier = composed {
    val enabled = LocalSilkMotionEnabled.current
    if (!enabled) return@composed this

    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, animationSpec = tween(SilkMotion.scaledMs(950), easing = LinearEasing))
        }
    }

    val p = progress.value
    if (p <= 0f || p >= 1f) return@composed this

    val ringAlpha = if (p < 0.2f) p / 0.2f else (1f - (p - 0.2f) / 0.8f)
    this.drawWithContent {
        drawContent()
        val strokePx = 1.5.dp.toPx()
        val radiusPx = cornerRadius.toPx()
        drawRoundRect(
            color = color.copy(alpha = ringAlpha.coerceIn(0f, 0.85f)),
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = strokePx),
        )
    }
}

/**
 * `qs-shimmer` animated gradient brush for active thinking / streaming status text.
 */
@Composable
fun rememberSilkShimmerBrush(baseColor: Color, highlightColor: Color): Brush {
    val enabled = LocalSilkMotionEnabled.current
    if (!enabled) return Brush.linearGradient(listOf(baseColor, baseColor))

    val transition = rememberInfiniteTransition(label = "qsShimmer")
    val offset by transition.animateFloat(
        initialValue = -180f,
        targetValue = 520f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "qsShimmerX",
    )
    return Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(offset, 0f),
        end = Offset(offset + 180f, 0f),
    )
}
