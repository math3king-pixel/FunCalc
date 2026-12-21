package com.example.funcalc

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** 굴러가는 주사위. 인원이 6명 이하면 눈(점), 7명 이상이면 숫자 면. */
@Composable
fun DiceRoller(
    people: Int,
    payer: Int?,
    onTick: () -> Unit,
    onResult: (Int) -> Unit,
) {
    var face by remember { mutableIntStateOf(payer ?: 1) }
    var rolling by remember { mutableStateOf(false) }
    val spin = remember { Animatable(0f) }
    val hop = remember { Animatable(1f) }
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    fun roll() {
        if (rolling) return
        rolling = true
        val result = Random.nextInt(1, people + 1)
        scope.launch {
            launch {
                spin.snapTo(0f)
                spin.animateTo(1080f, tween(1300, easing = FastOutSlowInEasing))
            }
            launch {
                hop.snapTo(0f)
                hop.animateTo(1f, tween(1300, easing = LinearEasing))
            }
            var wait = 40L
            while (wait < 260L) {
                face = Random.nextInt(1, people + 1)
                onTick()
                delay(wait)
                wait = (wait * 1.18).toLong() + 6
            }
            delay(150)
            face = result
            rolling = false
            onResult(result)
            pop.snapTo(1.45f)
            pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 300f))
        }
    }

    // 통통 튀다가 잦아드는 높이
    val bounce = abs(sin(hop.value * PI * 3)).toFloat() * (1f - hop.value) * 34f

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(58.dp)
                .graphicsLayer {
                    translationY = -bounce * density
                    rotationX = spin.value
                    rotationZ = spin.value / 3f
                    scaleX = pop.value
                    scaleY = pop.value
                    cameraDistance = 14f * density
                }
                .shadow(8.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(Color.White, Color(0xFFE3E3EC))))
                .clickable { roll() },
            contentAlignment = Alignment.Center,
        ) {
            if (people <= 6) {
                DicePips(face)
            } else {
                Text("$face", color = Color(0xFF263238), fontSize = 28.sp, fontWeight = FontWeight.Black)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x33FFFFFF))
                    .clickable { roll() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(if (rolling) "🎲 두구두구두구…" else "🎲 누가 쏠까?", color = Color.White, fontSize = 14.sp)
            }
            if (!rolling && payer != null) {
                Text(
                    "🎉 ${payer}번 친구가 쏩니다!",
                    color = Color(0xFFFFD54F),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                )
            }
        }
    }
}

@Composable
private fun DicePips(n: Int) {
    Canvas(Modifier.fillMaxSize().padding(9.dp)) {
        val r = size.minDimension * 0.11f
        val color = if (n == 1) Color(0xFFE53935) else Color(0xFF263238)
        fun pip(x: Float, y: Float, scale: Float = 1f) =
            drawCircle(color, r * scale, Offset(size.width * x, size.height * y))
        val l = 0.18f
        val m = 0.5f
        val h = 0.82f
        when (n) {
            1 -> pip(m, m, 1.6f)
            2 -> { pip(l, l); pip(h, h) }
            3 -> { pip(l, l); pip(m, m); pip(h, h) }
            4 -> { pip(l, l); pip(h, l); pip(l, h); pip(h, h) }
            5 -> { pip(l, l); pip(h, l); pip(m, m); pip(l, h); pip(h, h) }
            else -> { pip(l, l); pip(h, l); pip(l, m); pip(h, m); pip(l, h); pip(h, h) }
        }
    }
}
