package com.example.funcalc

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

class DivideByZero : Exception()

data class Lucky(val emoji: String, val message: String)

object Calc {
    private val MC = MathContext(34)
    private val SHOW = MathContext(15, RoundingMode.HALF_UP)

    /** Evaluates an expression written with display symbols (× ÷ − %). */
    fun evaluate(display: String): BigDecimal {
        val src = display.replace('×', '*').replace('÷', '/').replace('−', '-').replace(",", "")
        val p = Parser(src)
        val v = p.parseExpr()
        if (p.pos != src.length) throw IllegalArgumentException("trailing input")
        return v
    }

    private class Parser(val s: String) {
        var pos = 0
        fun peek(): Char? = if (pos < s.length) s[pos] else null

        fun parseExpr(): BigDecimal {
            var v = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v = v.add(parseTerm(), MC) }
                    '-' -> { pos++; v = v.subtract(parseTerm(), MC) }
                    else -> return v
                }
            }
        }

        fun parseTerm(): BigDecimal {
            var v = parseFactor()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v = v.multiply(parseFactor(), MC) }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d.signum() == 0) throw DivideByZero()
                        v = v.divide(d, MC)
                    }
                    '(' -> v = v.multiply(parseFactor(), MC) // 2(3) = 6
                    else -> return v
                }
            }
        }

        fun parseFactor(): BigDecimal {
            if (peek() == '-') { pos++; return parseFactor().negate() }
            if (peek() == '+') { pos++; return parseFactor() }
            var v = parsePrimary()
            while (peek() == '%') { pos++; v = v.divide(BigDecimal(100), MC) }
            return v
        }

        fun parsePrimary(): BigDecimal {
            val c = peek() ?: throw IllegalArgumentException("unexpected end")
            if (c == '(') {
                pos++
                val v = parseExpr()
                if (peek() != ')') throw IllegalArgumentException("missing )")
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("number expected")
            return BigDecimal(s.substring(start, pos))
        }
    }

    /** Plain number string, safe to feed back into [evaluate]. */
    fun toPlain(v: BigDecimal): String {
        val r = v.round(SHOW).stripTrailingZeros()
        return if (r.signum() == 0) "0" else r.toPlainString()
    }

    /** Number for display: grouped, or scientific when huge or tiny. */
    fun pretty(v: BigDecimal): String {
        val r = v.round(SHOW).stripTrailingZeros()
        if (r.signum() == 0) return "0"
        val abs = r.abs()
        if (abs >= BigDecimal("1e15") || abs < BigDecimal("1e-9")) {
            return r.toString().replace("E+", "e").replace("E", "e").replace('-', '−')
        }
        return group(r.toPlainString()).replace('-', '−')
    }

    fun group(num: String): String {
        val neg = num.startsWith("-")
        val body = if (neg) num.substring(1) else num
        val dot = body.indexOf('.')
        val intPart = if (dot >= 0) body.substring(0, dot) else body
        val rest = if (dot >= 0) body.substring(dot) else ""
        val grouped = intPart.reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + rest
    }

    fun groupExpression(expr: String): String =
        Regex("\\d+(\\.\\d*)?").replace(expr) { m -> group(m.value) }

    // ---- 한글 읽기 ----
    private val DIGITS = arrayOf("영", "일", "이", "삼", "사", "오", "육", "칠", "팔", "구")
    private val SMALL = arrayOf("", "십", "백", "천")
    private val BIG = arrayOf("", "만", "억", "조", "경", "해", "자")

    fun korean(v: BigDecimal): String? {
        val r = v.round(SHOW).stripTrailingZeros()
        if (r.abs() >= BigDecimal("1e28")) return null
        val abs = r.abs()
        val intPart = abs.setScale(0, RoundingMode.DOWN).toBigInteger()
        val frac = abs.subtract(BigDecimal(intPart))
        val sb = StringBuilder()
        if (r.signum() < 0) sb.append("마이너스 ")
        sb.append(if (intPart.signum() == 0) "영" else intKorean(intPart))
        if (frac.signum() != 0) {
            sb.append(" 점 ")
            frac.stripTrailingZeros().toPlainString().substringAfter('.').forEach { sb.append(DIGITS[it - '0']) }
        }
        return sb.toString()
    }

    private fun intKorean(n: BigInteger): String {
        val groups = n.toString().reversed().chunked(4).map { it.reversed() }
        val parts = mutableListOf<String>()
        for (i in groups.indices.reversed()) {
            val g = groups[i].padStart(4, '0')
            if (g == "0000") continue
            val sb = StringBuilder()
            for (j in 0 until 4) {
                val d = g[j] - '0'
                if (d == 0) continue
                val unit = SMALL[3 - j]
                if (d == 1 && unit.isNotEmpty()) sb.append(unit) else sb.append(DIGITS[d]).append(unit)
            }
            parts.add(sb.toString() + BIG[i])
        }
        return parts.joinToString(" ")
    }

    // ---- 행운의 숫자 ----
    fun lucky(v: BigDecimal): Lucky? {
        val r = v.stripTrailingZeros()
        if (r.scale() > 0) return null
        return when (r.toBigInteger().toString()) {
            "7" -> Lucky("🍀", "럭키 세븐! 오늘 뭔가 될 것 같은데요?")
            "77", "777", "7777" -> Lucky("🎰", "잭팟!!! 7이 줄줄이")
            "42" -> Lucky("🌌", "삶, 우주, 그리고 모든 것의 답")
            "1004" -> Lucky("😇", "천사 등장!")
            "486" -> Lucky("💕", "사랑해 (4획·8획·6획)")
            "8282" -> Lucky("🏃", "빨리빨리!")
            "1111" -> Lucky("🥢", "빼빼로 데이!")
            "1225" -> Lucky("🎄", "메리 크리스마스!")
            "119" -> Lucky("🚒", "삐뽀삐뽀 출동!")
            "365" -> Lucky("📅", "1년 내내 화이팅!")
            else -> null
        }
    }
}
