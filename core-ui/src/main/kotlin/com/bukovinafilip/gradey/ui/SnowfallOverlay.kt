package com.bukovinafilip.gradey.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.sin

/**
 * Light snow falling behind the top of Today while Christmas season is active (iOS `SnowfallView`).
 * Purely decorative: no hit testing, hidden from TalkBack, disabled when system animations are off,
 * and paused when the lifecycle is not resumed.
 */
@Composable
fun SnowfallOverlay(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    if (reduceMotion) return

    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = MaterialTheme.gradeyColors.isDark
    val flakeColor = if (isDark) GradeyColors.White else GradeyColors.SnowFlakeLight
    val density = LocalDensity.current.density

    var elapsedSeconds by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastFrameNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastFrameNanos != 0L) {
                        val deltaNanos = frameNanos - lastFrameNanos
                        if (deltaNanos >= 33_000_000L) {
                            elapsedSeconds += deltaNanos / 1_000_000_000.0
                            lastFrameNanos = frameNanos
                        }
                    } else {
                        lastFrameNanos = frameNanos
                    }
                }
            }
        }
    }

    Canvas(modifier.clearAndSetSemantics { }) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        val time = elapsedSeconds
        for (flake in SnowFlakes) {
            val diameterPx = (flake.diameterDp * density).toFloat()
            val speedPx = flake.speedDp * density
            val swayPx = flake.swayDp * density
            val travel = height + diameterPx * 2.0
            val rawY = (flake.phase * travel + time * speedPx) % travel
            val y = (rawY - diameterPx).toFloat()
            val x = (flake.x * width + sin(time * flake.swaySpeed + flake.phase * PI * 2.0) * swayPx).toFloat()
            val progress = (y / height).coerceIn(0f, 1f)
            val maskAlpha = if (progress <= 0.55f) 1f else ((1f - progress) / 0.45f).coerceIn(0f, 1f)
            val alpha = (flake.opacity * maskAlpha).toFloat()
            if (alpha > 0.005f) {
                drawCircle(
                    color = flakeColor.copy(alpha = alpha),
                    radius = diameterPx / 2f,
                    center = Offset(x, y),
                )
            }
        }
    }
}

private data class SnowFlake(
    val x: Double,
    val phase: Double,
    val diameterDp: Double,
    val speedDp: Double,
    val swayDp: Double,
    val swaySpeed: Double,
    val opacity: Double,
)

private val SnowFlakes: List<SnowFlake> = List(42) { seed ->
    val rng = SplitMix64((seed + 1).toULong())
    SnowFlake(
        x = rng.nextDouble(0.0, 1.0),
        phase = rng.nextDouble(0.0, 1.0),
        diameterDp = rng.nextDouble(2.0, 5.0),
        speedDp = rng.nextDouble(18.0, 40.0),
        swayDp = rng.nextDouble(4.0, 14.0),
        swaySpeed = rng.nextDouble(0.4, 1.1),
        opacity = rng.nextDouble(0.45, 0.9),
    )
}

/** SplitMix64, matching iOS `SnowfallView.SeededGenerator` so flakes are identical every launch. */
private class SplitMix64(seed: ULong) {
    private var state: ULong = seed * 0x9E37_79B9_7F4A_7C15uL

    private fun nextULong(): ULong {
        state += 0x9E37_79B9_7F4A_7C15uL
        var value = state
        value = (value xor (value shr 30)) * 0xBF58_476D_1CE4_E5B9uL
        value = (value xor (value shr 27)) * 0x94D0_49BB_1331_11EBuL
        return value xor (value shr 31)
    }

    fun nextDouble(min: Double, max: Double): Double {
        val unit = (nextULong() shr 11).toDouble() / (1uL shl 53).toDouble()
        return min + unit * (max - min)
    }
}
