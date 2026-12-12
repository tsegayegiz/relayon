package com.relayon.app.ui.intro

import com.relayon.app.ui.tr
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.relayon.app.ui.components.RelayonMark
import com.relayon.app.ui.theme.Rc
import com.relayon.app.ui.theme.Type
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

private val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Cold-start reveal: the mark draws itself, the arrows relay, then the name rises in. */
@Composable
fun IntroScreen(onDone: () -> Unit) {
    val draw = remember { Animatable(0f) }
    val flow = remember { Animatable(0f) }
    val word = remember { Animatable(0f) }
    val tag = remember { Animatable(0f) }
    val exit = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        draw.animateTo(1f, tween(750, easing = EaseOut))
        val a = async { flow.animateTo(1f, tween(260)); flow.animateTo(0f, tween(420, easing = EaseOut)) }
        val b = async { delay(80); word.animateTo(1f, tween(520, easing = EaseOut)) }
        val c = async { delay(260); tag.animateTo(1f, tween(520, easing = EaseOut)) }
        a.await(); b.await(); c.await()
        delay(380)
        exit.animateTo(0f, tween(260))
        onDone()
    }

    Box(
        Modifier.fillMaxSize().background(Rc.Bg).graphicsLayer { alpha = exit.value },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RelayonMark(112.dp, progress = draw.value, flow = flow.value)
            Spacer(Modifier.height(28.dp))
            Text(
                "Relayon",
                style = Type.Display,
                color = Rc.Ink,
                modifier = Modifier.graphicsLayer {
                    alpha = word.value
                    translationY = (1f - word.value) * 24.dp.toPx()
                },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Every payment, relayed."),
                style = Type.Body,
                color = Rc.TextSecondary,
                modifier = Modifier.graphicsLayer {
                    alpha = tag.value
                    translationY = (1f - tag.value) * 16.dp.toPx()
                },
            )
        }
        Text(
            tr("BANK SMS · STAFF SMS · TELEGRAM"),
            style = Type.Label,
            color = Rc.TextMuted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .graphicsLayer { alpha = tag.value },
        )
    }
}
