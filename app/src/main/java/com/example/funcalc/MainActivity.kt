package com.example.funcalc

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { CalculatorScreen() }
        }
    }
}

data class HistoryItem(val expr: String, val result: String, val plain: String)

private val BACKGROUND = Brush.verticalGradient(listOf(Color(0xFF241046), Color(0xFF0B0B14)))
private val ACCENT = Color(0xFFFFD54F)
private val OPS = charArrayOf('+', '−', '×', '÷')
private val ZERO_MESSAGES = listOf(
    "💥 0으로 나누면 우주가 터져요",
    "😭 수학 선생님이 울고 계십니다",
    "🕳️ 그건 블랙홀 만드는 공식이에요",
    "🙅 0은 나눠 가질 수 없어요",
)

private fun tryEval(expr: String): BigDecimal? {
    var s = expr.trimEnd('+', '−', '×', '÷', '.', '(')
    if (s.isEmpty()) return null
    val open = s.count { it == '(' } - s.count { it == ')' }
    if (open > 0) s += ")".repeat(open)
    return try { Calc.evaluate(s) } catch (_: Exception) { null }
}

@Composable
fun CalculatorScreen() {
    var expr by remember { mutableStateOf("") }
    var justEvaluated by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>("👋 흔들면 지워져요. 행운의 숫자도 찾아보세요!") }
    val history = remember { mutableStateListOf<HistoryItem>() }
    var showHistory by remember { mutableStateOf(false) }
    var showSplit by remember { mutableStateOf(false) }
    var people by remember { mutableIntStateOf(2) }
    var payer by remember { mutableStateOf<Int?>(null) }
    val depth = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    val preview = remember(expr) { tryEval(expr) }

    fun doShake() {
        scope.launch {
            repeat(6) { i -> shake.animateTo(if (i % 2 == 0) 22f else -22f, tween(45)) }
            shake.animateTo(0f, tween(45))
        }
    }

    fun diveTo(target: Float) {
        val t = metersToPos(target.coerceIn(-MOON_ALT, MAX_DEPTH))
        val dist = abs(t - depth.value)
        val ms = (900 + sqrt(dist) * 30).toInt().coerceAtMost(5000)
        scope.launch { depth.animateTo(t, tween(ms, easing = FastOutSlowInEasing)) }
    }

    fun evaluateNow() {
        var full = expr.trimEnd(*OPS)
        if (full.isEmpty()) return
        val open = full.count { it == '(' } - full.count { it == ')' }
        if (open > 0) full += ")".repeat(open)
        try {
            val v = Calc.evaluate(full)
            val plain = Calc.toPlain(v).replace('-', '−')
            history.add(0, HistoryItem(Calc.groupExpression(full), Calc.pretty(v), plain))
            if (history.size > 30) history.removeAt(history.lastIndex)
            expr = plain
            justEvaluated = true
            payer = null
            val raw = v.toDouble()
            diveTo(raw.toFloat())
            message = when {
                raw > MAX_DEPTH -> "🌏 지구 뚫기 직전! 가장 깊은 바다(약 11,000m)까지만 가요"
                raw < -MOON_ALT -> "🌕 달까지가 끝이에요! (384,400km)"
                raw == -MOON_ALT.toDouble() -> "🌕 달 착륙 성공! 작은 지느러미, 위대한 도약"
                else -> Calc.lucky(v)?.let { "${it.emoji} ${it.message}" }
                    ?: if (raw < -KARMAN_ALT) "🧑‍🚀 우주 진출! 헬멧 착용 완료" else null
            }
        } catch (_: DivideByZero) {
            message = ZERO_MESSAGES.random()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            doShake()
        } catch (_: Exception) {
            message = "🤔 식이 좀 이상해요"
            doShake()
        }
    }

    fun press(k: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        message = null
        val last = expr.lastOrNull()
        when {
            k == "AC" -> { expr = ""; justEvaluated = false; showSplit = false; diveTo(0f) }
            k == "⌫" -> { expr = expr.dropLast(1); justEvaluated = false }
            k == "=" -> evaluateNow()
            k == "()" -> {
                justEvaluated = false
                val open = expr.count { it == '(' } - expr.count { it == ')' }
                expr += if (open > 0 && last != null && (last.isDigit() || last == ')' || last == '%')) ")" else "("
            }
            k == "%" -> {
                justEvaluated = false
                if (last != null && (last.isDigit() || last == ')')) expr += "%"
            }
            k == "." -> {
                if (justEvaluated) { expr = ""; justEvaluated = false }
                val seg = expr.takeLastWhile { it.isDigit() || it == '.' }
                if (!seg.contains('.')) expr += if (seg.isEmpty()) "0." else "."
            }
            k[0].isDigit() -> {
                if (justEvaluated) { expr = ""; justEvaluated = false }
                val l = expr.lastOrNull()
                if (l == ')' || l == '%') expr += "×"
                expr += k
            }
            else -> { // operator
                justEvaluated = false
                when {
                    last == null -> if (k == "−") expr = "−"
                    last == '(' -> if (k == "−") expr += "−"
                    last in OPS -> {
                        expr = expr.dropLast(1)
                        if (expr.isNotEmpty() || k == "−") expr += k
                    }
                    last == '.' -> expr = expr.dropLast(1) + k
                    else -> expr += k
                }
            }
        }
    }

    // 흔들어서 지우기
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        var lastShake = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                if (g > 2.5f && now - lastShake > 1200) {
                    lastShake = now
                    if (expr.isNotEmpty()) {
                        expr = ""
                        justEvaluated = false
                        showSplit = false
                        diveTo(0f)
                        message = "🌪️ 흔들어서 싹 지웠어요!"
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { sm.unregisterListener(listener) }
    }

    Box(Modifier.fillMaxSize().background(BACKGROUND)) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(16.dp)
                .offset { IntOffset(shake.value.roundToInt(), 0) }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "펀계산기 ✨", color = Color.White, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                Pill(if (showHistory) "✕ 닫기" else "🕘 기록 ${history.size}") { showHistory = !showHistory }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(28.dp))
            ) {
                if (showHistory) {
                    Box(Modifier.fillMaxSize().background(Color(0x22FFFFFF)).padding(horizontal = 16.dp)) {
                        HistoryList(history) { item ->
                            expr = item.plain
                            justEvaluated = true
                            showHistory = false
                            tryEval(item.plain)?.let { diveTo(it.toFloat()) }
                        }
                    }
                } else {
                    OceanScene(depth.value, depth.velocity, Modifier.fillMaxSize())
                    val compact = showSplit
                    DepthBadge(posToMeters(depth.value), compact, Modifier.align(Alignment.TopEnd).padding(10.dp))
                    Display(expr, preview, justEvaluated, message, compact, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                }
            }

            val total = preview
            AnimatedVisibility(showSplit && total != null && total.signum() > 0) {
                if (total != null) {
                    SplitPanel(
                        total = total,
                        people = people,
                        payer = payer,
                        onPeople = { people = it.coerceIn(2, 20); payer = null },
                        onTick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onRolled = {
                            payer = it
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill(if (showSplit) "👥 N빵 닫기" else "👥 N빵 하기") {
                    showSplit = !showSplit
                    if (showSplit && (preview == null || preview.signum() <= 0)) {
                        message = "💸 먼저 금액을 계산해 주세요"
                    }
                }
                Text("📳 흔들면 지워져요", color = Color(0x88FFFFFF), fontSize = 13.sp)
            }

            Keypad(::press)
        }

    }
}

@Composable
private fun Display(
    expr: String,
    preview: BigDecimal?,
    justEvaluated: Boolean,
    message: String?,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x66000000))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.End,
    ) {
        if (message != null && !compact) {
            Text(message, color = ACCENT, fontSize = 16.sp, textAlign = TextAlign.End)
            Spacer(Modifier.height(6.dp))
        }
        val shown = if (expr.isEmpty()) "0" else Calc.groupExpression(expr)
        val size = when {
            compact -> 26.sp
            shown.length <= 9 -> 44.sp
            shown.length <= 14 -> 34.sp
            else -> 26.sp
        }
        Text(
            shown, color = Color.White, fontSize = size, lineHeight = size * 1.1f,
            fontWeight = FontWeight.Light, textAlign = TextAlign.End, maxLines = 3,
        )
        if (compact) return@Column
        if (!justEvaluated && preview != null && expr.any { it in "+−×÷%" }) {
            Text("= ${Calc.pretty(preview)}", color = Color(0xBBFFFFFF), fontSize = 22.sp)
        }
        val ko = preview?.let { Calc.korean(it) }
        if (ko != null) {
            Spacer(Modifier.height(4.dp))
            Text("🗣️ $ko", color = Color(0xFFB39DDB), fontSize = 15.sp, textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun HistoryList(history: List<HistoryItem>, onPick: (HistoryItem) -> Unit) {
    if (history.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("아직 계산 기록이 없어요 📭", color = Color(0x99FFFFFF))
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(history) { h ->
            Column(
                Modifier.fillMaxWidth().clickable { onPick(h) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text(h.expr, color = Color(0x99FFFFFF), fontSize = 15.sp)
                Text("= ${h.result}", color = Color.White, fontSize = 24.sp)
            }
            HorizontalDivider(color = Color(0x22FFFFFF))
        }
    }
}

@Composable
private fun SplitPanel(
    total: BigDecimal,
    people: Int,
    payer: Int?,
    onPeople: (Int) -> Unit,
    onTick: () -> Unit,
    onRolled: (Int) -> Unit,
) {
    val exact = total.divide(BigDecimal(people), 2, RoundingMode.HALF_UP)
    val rounded = total.divide(BigDecimal(people * 100), 0, RoundingMode.CEILING).multiply(BigDecimal(100))
    val bonus = rounded.multiply(BigDecimal(people)).subtract(total)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x22FFFFFF))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("👥 몇 명이서?", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            RoundButton("−") { onPeople(people - 1) }
            Text("${people}명", color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 14.dp))
            RoundButton("+") { onPeople(people + 1) }
        }
        Text("1인당 ${Calc.pretty(exact)}원", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "100원 단위 올림 → ${Calc.pretty(rounded)}원씩 (총무 +${Calc.pretty(bonus)}원 😎)",
            color = Color(0xCCFFFFFF), fontSize = 14.sp,
        )
        Spacer(Modifier.height(4.dp))
        DiceRoller(people = people, payer = payer, onTick = onTick, onResult = onRolled)
    }
}

@Composable
private fun Keypad(onPress: (String) -> Unit) {
    val rows = listOf(
        listOf("AC", "()", "%", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "+"),
        listOf("⌫", "0", ".", "="),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k -> CalcKey(k, Modifier.weight(1f), onPress) }
            }
        }
    }
}

@Composable
private fun CalcKey(label: String, modifier: Modifier, onPress: (String) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, label = "keyScale")
    val bg: Brush = when (label) {
        "=" -> Brush.linearGradient(listOf(Color(0xFFFF5F9E), Color(0xFFFF9A3D)))
        "÷", "×", "−", "+" -> SolidColor(Color(0xFFFF8A3D))
        "AC", "()", "%", "⌫" -> SolidColor(Color(0x55A78BFA))
        else -> SolidColor(Color(0x22FFFFFF))
    }
    Box(
        modifier
            .height(62.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .clickable(interactionSource = source, indication = LocalIndication.current) { onPress(label) },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x33FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun RoundButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Color(0x44FFFFFF)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 20.sp)
    }
}
