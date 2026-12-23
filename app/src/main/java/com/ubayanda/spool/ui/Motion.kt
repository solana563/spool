package com.ubayanda.spool.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Overshoots then settles, like anime.js "outBack". */
val OutBack = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/**
 * Fades, rises and scales its content in. Give neighbours increasing indexes for a stagger.
 * Plays once per visit to a screen, so scrolling back up doesn't replay it.
 */
@Composable
fun Entrance(index: Int, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            progress.animateTo(1f, tween(450, delayMillis = index.coerceAtMost(8) * 60, easing = OutBack))
            played = true
        }
    }
    Box(
        modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 36.dp.toPx()
            scaleX = 0.94f + 0.06f * p
            scaleY = 0.94f + 0.06f * p
        },
        content = content,
    )
}

/** A gentle flicker. Offset by index so neighbouring flames don't move together. */
@Composable
fun Modifier.flicker(index: Int): Modifier {
    val transition = rememberInfiniteTransition(label = "flame")
    val scale by transition.animateFloat(
        0.9f, 1.08f,
        infiniteRepeatable(tween(520 + index * 45), RepeatMode.Reverse),
        label = "flicker",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Two counter-rotating arcs shown while the boost is applied. */
@Composable
fun BoostSpinner(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "boost")
    val angle by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angle",
    )
    Canvas(modifier.size(84.dp)) {
        val stroke = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
        val inset = 16.dp.toPx()
        drawArc(Orange, angle, 250f, false, style = stroke)
        drawArc(
            Pink, -angle * 2, 160f, false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            style = stroke,
        )
    }
}
