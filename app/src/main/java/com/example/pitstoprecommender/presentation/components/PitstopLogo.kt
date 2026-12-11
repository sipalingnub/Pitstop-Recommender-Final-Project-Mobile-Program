package com.example.pitstoprecommender.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.pitstoprecommender.R
import com.example.pitstoprecommender.presentation.theme.PitstopColor

/*
 * The PIT logo (docs/asset/PitStopLogo.png) drawn from two layers so the flags can wave on their own:
 * res/drawable-nodpi/ic_logo_flags.png and ic_logo_text.png. The fractions below are each layer's
 * position in the original 1214 px square, so the composed tile matches the source image.
 */
private const val FLAGS_X = 0.0881f
private const val FLAGS_Y = 0.1647f
private const val FLAGS_W = 0.8130f
private const val FLAGS_H = 0.4201f
private const val TEXT_X = 0.3007f
private const val TEXT_Y = 0.6903f
private const val TEXT_W = 0.3979f
private const val TEXT_H = 0.1442f

/** Where the two poles cross, inside the flags layer: the flags swing around this point. */
private val FLAGS_PIVOT = TransformOrigin(0.497f, 0.53f)

/**
 * White rounded tile with the logo. [flagAngle] rotates the flags; [textAlpha] and [textOffset]
 * (in tile fractions) animate the "PIT" lettering.
 */
@Composable
private fun LogoTile(size: Dp, flagAngle: Float, textAlpha: Float = 1f, textOffset: Float = 0f, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.22f)
    Box(modifier.size(size).shadow(8.dp, shape).background(Color.White, shape)) {
        Image(
            painter = painterResource(R.drawable.ic_logo_flags),
            contentDescription = null,
            modifier = Modifier
                .offset(x = size * FLAGS_X, y = size * FLAGS_Y)
                .size(width = size * FLAGS_W, height = size * FLAGS_H)
                .graphicsLayer { rotationZ = flagAngle; transformOrigin = FLAGS_PIVOT },
        )
        Image(
            painter = painterResource(R.drawable.ic_logo_text),
            contentDescription = "PIT",
            modifier = Modifier
                .offset(x = size * TEXT_X, y = size * (TEXT_Y + textOffset))
                .size(width = size * TEXT_W, height = size * TEXT_H)
                .graphicsLayer { alpha = textAlpha },
        )
    }
}

/** Continuous waving: the flags swing back and forth around the crossing point. */
@Composable
private fun wavingAngle(maxDegrees: Float = 8f, periodMs: Int = 650): Float {
    val wave = rememberInfiniteTransition(label = "flagWave")
    val angle by wave.animateFloat(
        initialValue = -maxDegrees,
        targetValue = maxDegrees,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flagAngle",
    )
    return angle
}

/** Full-screen splash shown while the app starts: the tile pops in, flags wave, "PIT" slides up. */
@Composable
fun SplashLogo(modifier: Modifier = Modifier) {
    val scale = remember { Animatable(0.6f) }
    val textIn = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(350)
        textIn.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
    }
    Box(modifier.fillMaxSize().background(PitstopColor.Background), contentAlignment = Alignment.Center) {
        LogoTile(
            size = 160.dp,
            flagAngle = wavingAngle(),
            textAlpha = textIn.value,
            textOffset = 0.06f * (1f - textIn.value),
            modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        )
    }
}

/** Loading indicator for trip planning: waving logo with the current [label] underneath. */
@Composable
fun PitstopLoader(label: String, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LogoTile(size = size, flagAngle = wavingAngle())
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = PitstopColor.Navy)
    }
}
