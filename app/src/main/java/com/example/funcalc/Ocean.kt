package com.example.funcalc

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.random.Random

const val MAX_DEPTH = 11_000f        // 마리아나 해구
const val MOON_ALT = 384_400_000f    // 달까지 거리 (m)
const val KARMAN_ALT = 100_000f      // 우주의 시작
const val SPACE_ALT = 80_000f        // 헬멧 쓰는 높이

// ---- 좌표 변환 ----
// "pos"는 화면 세계의 세로 위치(dp). 바다는 1m = 1dp,
// 하늘은 1km 위부터 로그 스케일로 압축해서 달까지 한 번에 날아갈 수 있게 한다.
private const val LIN = 1000.0
private const val K = 1200.0

fun altToWorld(a: Double): Double = if (a <= LIN) a else LIN + K * ln(a / LIN)
fun worldToAlt(w: Double): Double = if (w <= LIN) w else LIN * exp((w - LIN) / K)

/** meters: 양수 = 수심, 음수 = 고도 */
fun metersToPos(m: Float): Float = if (m >= 0f) m else -altToWorld(-m.toDouble()).toFloat()
fun posToMeters(p: Float): Double = if (p >= 0f) p.toDouble() else -worldToAlt(-p.toDouble())

private val MOON_WORLD = -altToWorld(MOON_ALT.toDouble()).toFloat() - 150f

// ---- 색 ----
private val WATER_STOPS = listOf(
    0f to Color(0xFF4FC3F7),
    200f to Color(0xFF0288D1),
    1000f to Color(0xFF01386B),
    4000f to Color(0xFF061238),
    MAX_DEPTH to Color(0xFF01020A),
)

private val SKY_STOPS = listOf(
    0.0 to Color(0xFFE1F5FE),
    1_000.0 to Color(0xFFB3E5FC),
    5_000.0 to Color(0xFF64B5F6),
    12_000.0 to Color(0xFF1E88E5),
    30_000.0 to Color(0xFF1A237E),
    60_000.0 to Color(0xFF0D0F3A),
    100_000.0 to Color(0xFF04051A),
    MOON_ALT.toDouble() to Color(0xFF020210),
).map { (a, c) -> altToWorld(a).toFloat() to c }

private fun ramp(stops: List<Pair<Float, Color>>, x: Float): Color {
    if (x <= stops.first().first) return stops.first().second
    for (i in 1 until stops.size) {
        val (x0, c0) = stops[i - 1]
        val (x1, c1) = stops[i]
        if (x <= x1) return lerp(c0, c1, (x - x0) / (x1 - x0))
    }
    return stops.last().second
}

fun waterColor(depth: Float): Color = ramp(WATER_STOPS, depth)
private fun skyColor(skyWorld: Float): Color = ramp(SKY_STOPS, skyWorld)

private fun sampledBrush(fromY: Float, toY: Float, colorAt: (Float) -> Color): Brush {
    val n = 12
    val stops = Array(n + 1) { i ->
        val t = i / n.toFloat()
        t to colorAt(fromY + (toY - fromY) * t)
    }
    return Brush.verticalGradient(*stops, startY = fromY, endY = toY)
}

fun zoneName(meters: Double): String {
    if (meters >= 0) return when {
        meters < 200 -> "☀️ 햇빛 가득 표층"
        meters < 1000 -> "🌆 어스름 중층"
        meters < 4000 -> "🌑 깜깜한 심해"
        meters < 6000 -> "🦑 심연층"
        meters < MAX_DEPTH - 10 -> "🕳️ 초심해 해구"
        else -> "🏁 바다 맨 밑바닥!"
    }
    val alt = -meters
    return when {
        alt < 2 -> "🌊 수면"
        alt < 2_000 -> "☁️ 하늘을 나는 물고기"
        alt < 12_000 -> "✈️ 대류권 (비행기 고도)"
        alt < 50_000 -> "🎈 성층권"
        alt < KARMAN_ALT -> "🌌 중간권 · 우주 코앞"
        alt < 2_000_000 -> "🚀 우주! 지구 저궤도"
        alt < 36_000_000 -> "🛰️ 인공위성 동네"
        alt < MOON_ALT * 0.999 -> "☄️ 달로 가는 길"
        else -> "🌕 달 도착!"
    }
}

// ---- 지나가는 친구들 ----
private class Landmark(val world: Float, val emoji: String, val x: Float, val size: Int = 30)

private fun sea(depth: Float, emoji: String, x: Float, size: Int = 30) = Landmark(depth, emoji, x, size)
private fun sky(alt: Double, emoji: String, x: Float, size: Int = 30) =
    Landmark(-altToWorld(alt).toFloat(), emoji, x, size)

private val LANDMARKS = listOf(
    // 우주
    sky(100_000_000.0, "☄️", 0.12f, 34),
    sky(200_000_000.0, "🌍", 0.75f, 40),
    sky(35_786_000.0, "🛰️", 0.78f),
    sky(5_000_000.0, "🛸", 0.12f, 34),
    sky(1_000_000.0, "🧑‍🚀", 0.78f),
    sky(400_000.0, "🛰️", 0.12f, 36),
    sky(70_000.0, "🌠", 0.78f),
    sky(30_000.0, "🎈", 0.12f),
    sky(10_000.0, "✈️", 0.78f),
    sky(4_000.0, "🪂", 0.12f),
    sky(1_500.0, "☁️", 0.72f, 40),
    sky(700.0, "🐦", 0.15f),
    sky(250.0, "☁️", 0.75f, 36),
    // 바다
    sea(40f, "🐠", 0.78f),
    sea(130f, "🐢", 0.1f),
    sea(260f, "🐬", 0.75f, 36),
    sea(450f, "🦈", 0.1f, 38),
    sea(700f, "🪼", 0.78f),
    sea(1000f, "🐋", 0.1f, 44),
    sea(1600f, "🦑", 0.78f),
    sea(2500f, "🐙", 0.12f),
    sea(3800f, "🦐", 0.78f, 24),
    sea(5200f, "🐡", 0.12f),
    sea(7500f, "🦀", 0.78f, 26),
    sea(10950f, "💎", 0.15f, 26),
)

private val SKY_TICKS: List<Double> = buildList {
    for (a in 100..900 step 100) add(a.toDouble())
    var base = 1_000.0
    while (base < MOON_ALT) {
        for (k in listOf(1.0, 2.0, 5.0)) if (base * k < MOON_ALT * 0.9) add(base * k)
        base *= 10
    }
}

private fun altLabel(alt: Double): String =
    if (alt >= 1000) "${Calc.group((alt / 1000).roundToLong().toString())}km"
    else "${Calc.group(alt.roundToLong().toString())}m"

private class Star(val x: Float, val y: Float, val r: Float, val phase: Float)

@Composable
fun OceanScene(pos: Float, velocity: Float, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "ocean")
    val time by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(1_000_000, easing = LinearEasing)),
        label = "time",
    )
    val measurer = rememberTextMeasurer()
    val tickStyle = TextStyle(color = Color(0x99FFFFFF), fontSize = 11.sp)
    val karmanStyle = TextStyle(color = Color(0xCCB388FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    val stars = remember {
        val rnd = Random(7)
        List(80) { Star(rnd.nextFloat(), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 1.6f, rnd.nextFloat() * 6f) }
    }
    val dens = LocalDensity.current.density
    val altitude = -posToMeters(pos)

    BoxWithConstraints(modifier) {
        val ppm = dens
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val cy = h * 0.42f
        val swim = time * 0.55f
        val fishX = w / 2f + sin(swim) * w * 0.22f
        val facing = if (cos(swim) >= 0f) 1f else -1f
        val fishY = cy + sin(time * 2.2f) * 4f * dens
        val pitch = (velocity * 0.12f).coerceIn(-55f, 55f)
        val s = 26f * dens
        fun worldAt(y: Float) = pos + (y - cy) / ppm
        fun yOf(world: Float) = cy + (world - pos) * ppm

        Canvas(Modifier.fillMaxSize()) {
            val surfaceY = yOf(0f)

            // 하늘 ~ 우주
            if (surfaceY > 0f) {
                val skyBottom = surfaceY.coerceAtMost(h)
                drawRect(sampledBrush(0f, skyBottom) { y -> skyColor(-worldAt(y)) }, size = Size(w, skyBottom))

                // 별
                stars.forEachIndexed { i, st ->
                    val sy = ((st.y * h - pos * ppm * 0.05f) % h + h) % h
                    if (sy < skyBottom) {
                        val alt = worldToAlt(-worldAt(sy).toDouble())
                        val a = ((alt - 25_000) / 70_000).toFloat().coerceIn(0f, 1f)
                        if (a > 0f) {
                            val tw = 0.6f + 0.4f * sin(time * 3f + st.phase + i)
                            drawCircle(Color.White.copy(alpha = a * tw), st.r * dens, Offset(st.x * w, sy))
                        }
                    }
                }

                // 카르만 라인
                val ky = yOf(-altToWorld(KARMAN_ALT.toDouble()).toFloat())
                if (ky in -20f..h + 20f) {
                    drawLine(
                        Color(0x99B388FF), Offset(0f, ky), Offset(w, ky), strokeWidth = 1.5f * dens,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * dens, 8f * dens)),
                    )
                    drawText(measurer, "카르만 라인 · 여기부터 우주!", topLeft = Offset(w * 0.3f, ky - 20f * dens), style = karmanStyle)
                }

                // 달
                val my = yOf(MOON_WORLD)
                val mr = 120f * dens
                if (my > -mr * 2 && my < h + mr) {
                    val mc = Offset(w / 2f, my)
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x55FFFDE7), Color.Transparent), center = mc, radius = mr * 1.6f),
                        radius = mr * 1.6f, center = mc,
                    )
                    drawCircle(Color(0xFFE0E0E0), mr, mc)
                    drawCircle(Color(0xFFBDBDBD), mr * 0.22f, mc + Offset(-mr * 0.35f, -mr * 0.2f))
                    drawCircle(Color(0xFFC7C7C7), mr * 0.14f, mc + Offset(mr * 0.4f, mr * 0.1f))
                    drawCircle(Color(0xFFBDBDBD), mr * 0.1f, mc + Offset(-mr * 0.05f, mr * 0.55f))
                    drawCircle(Color(0xFFC7C7C7), mr * 0.08f, mc + Offset(mr * 0.15f, -mr * 0.6f))
                }
            }

            // 바다
            val waterTop = (surfaceY + 6f * dens).coerceIn(0f, h)
            if (waterTop < h) {
                drawRect(
                    sampledBrush(waterTop, h) { y -> waterColor(worldAt(y)) },
                    topLeft = Offset(0f, waterTop),
                    size = Size(w, h - waterTop),
                )
            }

            // 물결
            if (surfaceY > -20f * dens && surfaceY < h + 20f * dens) {
                val wave = Path()
                var x = 0f
                wave.moveTo(0f, surfaceY + sin(time * 2f) * 5f * dens)
                while (x <= w) {
                    wave.lineTo(x, surfaceY + sin(x / (22f * dens) + time * 2f) * 5f * dens)
                    x += 6f
                }
                val line = Path().apply { addPath(wave) }
                wave.lineTo(w, surfaceY + 12f * dens)
                wave.lineTo(0f, surfaceY + 12f * dens)
                wave.close()
                drawPath(wave, waterColor(0f))
                drawPath(line, Color.White.copy(alpha = 0.8f), style = Stroke(2f * dens))
            }

            // 해저 바닥
            val floorY = yOf(MAX_DEPTH)
            if (floorY < h) {
                drawRect(Color(0xFF3B2C1A), topLeft = Offset(0f, floorY), size = Size(w, h - floorY + 1f))
                drawCircle(Color(0xFF4A3822), 60f * dens, Offset(w * 0.2f, floorY + 30f * dens))
                drawCircle(Color(0xFF4A3822), 80f * dens, Offset(w * 0.8f, floorY + 50f * dens))
            }

            // 눈금: 바다 50m 간격
            val viewTop = worldAt(0f)
            val viewBot = worldAt(h)
            var m = (floor(viewTop / 50f) * 50f).coerceAtLeast(50f)
            while (m <= viewBot && m < MAX_DEPTH) {
                val y = yOf(m)
                val major = m % 100f == 0f
                drawLine(Color(0x66FFFFFF), Offset(0f, y), Offset((if (major) 22f else 10f) * dens, y), strokeWidth = dens)
                if (major) {
                    drawText(measurer, "${Calc.group(m.toInt().toString())}m", topLeft = Offset(26f * dens, y - 8f * dens), style = tickStyle)
                }
                m += 50f
            }
            // 눈금: 하늘·우주
            if (viewTop < 0f) {
                for (a in SKY_TICKS) {
                    val y = yOf(-altToWorld(a).toFloat())
                    if (y < -20f || y > h + 20f) continue
                    drawLine(Color(0x66FFFFFF), Offset(0f, y), Offset(22f * dens, y), strokeWidth = dens)
                    drawText(measurer, altLabel(a), topLeft = Offset(26f * dens, y - 8f * dens), style = tickStyle)
                }
            }

            // 심해 조명
            val glow = ((pos - 800f) / 2000f).coerceIn(0f, 0.45f)
            if (glow > 0f) {
                val r = 130f * dens
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFF59D).copy(alpha = glow), Color.Transparent), center = Offset(fishX, fishY), radius = r),
                    radius = r,
                    center = Offset(fishX, fishY),
                )
            }

            // 공기방울
            if (pos > 3f) {
                for (i in 0 until 7) {
                    val p = (time * 0.45f + i / 7f) % 1f
                    val by = fishY - p * 170f * dens
                    if (by > surfaceY + 8f * dens) {
                        val bx = fishX + facing * s * 0.9f + sin(time * 3f + i) * 7f * dens
                        drawCircle(
                            Color.White.copy(alpha = 0.6f * (1f - p)),
                            radius = (2.5f + (i % 3) * 1.5f) * dens,
                            center = Offset(bx, by),
                            style = Stroke(1.2f * dens),
                        )
                    }
                }
            }

            // 물고기
            withTransform({
                translate(fishX, fishY)
                rotate(pitch * facing, pivot = Offset.Zero)
                scale(facing, 1f, pivot = Offset.Zero)
            }) {
                drawFish(
                    s, time,
                    lantern = pos > 1000f,
                    flying = pos < -1f,
                    helmet = altitude > SPACE_ALT,
                )
            }
        }

        // 지나가는 친구들
        LANDMARKS.forEachIndexed { i, lm ->
            val y = yOf(lm.world)
            if (y > -80f * dens && y < h + 80f * dens) {
                val x = lm.x * w + sin(time * 0.4f + i) * 14f * dens
                Text(
                    lm.emoji,
                    fontSize = lm.size.sp,
                    modifier = Modifier.offset { IntOffset(x.toInt(), (y - lm.size * dens * 0.7f).toInt()) },
                )
            }
        }
    }
}

private fun DrawScope.drawFish(s: Float, time: Float, lantern: Boolean, flying: Boolean, helmet: Boolean) {
    val wag = sin(time * 9f) * s * 0.18f
    val finColor = Color(0xFFFF7A59)

    // 꼬리
    val tail = Path().apply {
        moveTo(-s * 0.8f, 0f)
        lineTo(-s * 1.55f, -s * 0.55f + wag)
        quadraticTo(-s * 1.3f, wag, -s * 1.55f, s * 0.55f + wag)
        close()
    }
    drawPath(tail, finColor)

    // 등지느러미
    val fin = Path().apply {
        moveTo(-s * 0.45f, -s * 0.6f)
        quadraticTo(-s * 0.15f, -s * 1.15f + wag * 0.3f, s * 0.25f, -s * 0.64f)
        close()
    }
    drawPath(fin, finColor)

    // 몸통
    drawOval(Color(0xFFFFC94D), topLeft = Offset(-s, -s * 0.72f), size = Size(s * 2f, s * 1.44f))
    drawOval(Color(0xFFFFE6A3), topLeft = Offset(-s * 0.6f, s * 0.08f), size = Size(s * 1.3f, s * 0.52f))
    drawCircle(Color(0xFFFFB02E), s * 0.13f, Offset(-s * 0.5f, -s * 0.28f))
    drawCircle(Color(0xFFFFB02E), s * 0.09f, Offset(-s * 0.18f, -s * 0.45f))
    drawCircle(Color(0xFFFFB02E), s * 0.07f, Offset(-s * 0.7f, s * 0.05f))

    // 옆지느러미 (하늘에선 날개처럼 크게 퍼덕)
    val flap = if (flying) sin(time * 18f) * s * 0.5f else wag * 0.6f
    val sideLen = if (flying) 0.9f else 0.45f
    val side = Path().apply {
        moveTo(-s * 0.05f, s * 0.05f)
        lineTo(-s * sideLen, s * 0.3f + flap)
        lineTo(-s * 0.1f, s * 0.38f)
        close()
    }
    drawPath(side, Color(0xFFFF9A6B))

    // 눈 (가끔 깜빡)
    val eye = Offset(s * 0.45f, -s * 0.18f)
    if (time % 3.5f < 0.12f) {
        drawLine(Color(0xFF1A1A2E), eye - Offset(s * 0.2f, 0f), eye + Offset(s * 0.2f, 0f), strokeWidth = s * 0.07f)
    } else {
        drawCircle(Color.White, s * 0.27f, eye)
        drawCircle(Color(0xFF1A1A2E), s * 0.14f, eye + Offset(s * 0.07f, s * 0.02f))
        drawCircle(Color.White, s * 0.05f, eye + Offset(s * 0.11f, -s * 0.04f))
    }

    // 볼터치, 입
    drawCircle(Color(0x88FF6F91), s * 0.12f, Offset(s * 0.3f, s * 0.24f))
    drawArc(
        Color(0xFF8A3B12), 20f, 140f, false,
        topLeft = Offset(s * 0.68f, s * 0.02f), size = Size(s * 0.25f, s * 0.22f),
        style = Stroke(s * 0.06f),
    )

    // 심해 초롱불
    if (lantern) {
        val tip = Offset(s * 1.05f, -s * 1.15f)
        val stalk = Path().apply {
            moveTo(s * 0.2f, -s * 0.68f)
            quadraticTo(s * 0.5f, -s * 1.55f, tip.x, tip.y)
        }
        drawPath(stalk, Color(0xFFFFB02E), style = Stroke(s * 0.06f))
        val pulse = 0.7f + 0.3f * sin(time * 4f)
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFFFF59D).copy(alpha = pulse), Color.Transparent), center = tip, radius = s * 0.9f),
            radius = s * 0.9f,
            center = tip,
        )
        drawCircle(Color(0xFFFFFDE7), s * 0.13f, tip)
    }

    // 우주 헬멧
    if (helmet) {
        val c = Offset(-s * 0.1f, 0f)
        val r = s * 1.35f
        drawCircle(Color(0x33B3E5FC), r, c)
        drawCircle(Color(0xCCFFFFFF), r, c, style = Stroke(s * 0.08f))
        drawArc(
            Color(0xAAFFFFFF), 200f, 50f, false,
            topLeft = c - Offset(r * 0.75f, r * 0.75f), size = Size(r * 1.5f, r * 1.5f),
            style = Stroke(s * 0.1f),
        )
    }
}

@Composable
fun DepthBadge(meters: Double, compact: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x55000000))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.End,
    ) {
        val label = when {
            meters < -0.5 -> "↑ ${altLabel(-meters)}"
            else -> "${Calc.group(meters.roundToInt().toString())}m"
        }
        Text(label, color = Color.White, fontSize = if (compact) 20.sp else 30.sp, fontWeight = FontWeight.Bold)
        Text(zoneName(meters), color = Color(0xFFB3E5FC), fontSize = if (compact) 11.sp else 13.sp)
        if (compact) return@Column
        if (meters > 0.5) {
            Text("수압 약 ${Calc.group((meters.roundToInt() / 10 + 1).toString())}기압", color = Color(0x99FFFFFF), fontSize = 12.sp)
        } else if (-meters > KARMAN_ALT) {
            Text("지구에서 ${altLabel(-meters)} 떨어짐", color = Color(0x99FFFFFF), fontSize = 12.sp)
        }
    }
}
