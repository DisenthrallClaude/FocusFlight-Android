package com.focusflight.feature.focus

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.unit.max
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du

/** P1 header: greeting (local-time aware) + current city, with a staged cinematic entrance. */
@Composable
fun FocusHeader(greeting: String, city: String, modifier: Modifier = Modifier, animateIn: Boolean = true, weather: com.focusflight.core.data.Weather? = null) {
    val a1 = remember { Animatable(if (animateIn) 0f else 1f) }
    val a2 = remember { Animatable(if (animateIn) 0f else 1f) }
    LaunchedEffect(Unit) {
        a1.animateTo(1f, tween(1100, delayMillis = 350, easing = FFMotion.Cinematic))
    }
    LaunchedEffect(Unit) {
        a2.animateTo(1f, tween(1300, delayMillis = 560, easing = FFMotion.Cinematic))
    }
    Column(
        modifier
            .fillMaxSize()
            .padding(start = 30.8.du, top = max(28.4.du, WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 6.du)),
    ) {
        Text(
            greeting,
            style = FFType.title(22.8.dsp),
            color = FFColors.Steel400,
            modifier = Modifier.graphicsLayer {
                alpha = a1.value; translationY = (1f - a1.value) * 18f * density
            },
        )
        Spacer(Modifier.height(3.du))
        AnimatedContent(
            targetState = city,
            transitionSpec = {
                (fadeIn(tween(600)) + slideInVertically(tween(700, easing = FFMotion.Cinematic)) { it / 3 }) togetherWith
                    (fadeOut(tween(300)) + slideOutVertically(tween(400)) { -it / 3 })
            },
            label = "city",
        ) { c ->
            Text(
                c,
                style = FFType.display(38.dsp),
                color = FFColors.White,
                modifier = Modifier.graphicsLayer {
                    alpha = a2.value; translationY = (1f - a2.value) * 26f * density
                },
            )
        }
        // live conditions, fading in once Open-Meteo answers
        val wa by androidx.compose.animation.core.animateFloatAsState(if (weather != null) 1f else 0f, tween(900), label = "wx")
        if (weather != null || wa > 0f) {
            androidx.compose.foundation.layout.Row(Modifier.padding(top = 6.du).graphicsLayer { alpha = wa * a2.value }, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Icon(com.focusflight.core.designsystem.FFIcons.Weather, null, tint = FFColors.Steel400, modifier = Modifier.size(13.du))
                Spacer(Modifier.width(6.du))
                Text(weather?.let { "${it.tempC.toInt()}°  ${it.label}" } ?: "", style = FFType.label(12.5.dsp), color = FFColors.Steel400)
            }
        }
    }
}
