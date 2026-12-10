package com.example.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

enum class CriticalPointType {
    ROOT,
    LOCAL_MAX,
    LOCAL_MIN
}

data class CriticalPoint(
    val x: Double,
    val y: Double,
    val type: CriticalPointType
)

sealed interface MathParseResult {
    data class Success(val expression: CompiledExpression) : MathParseResult
    data class Error(val message: String) : MathParseResult
}

class CompiledExpression internal constructor(
    val rawExpression: String,
    private val rpn: List<RpnToken>
) {
    fun evaluate(x: Double): Double {
        val stack = DoubleArray(rpn.size.coerceAtLeast(16))
        var sp = 0
        for (token in rpn) {
            when (token) {
                is RpnToken.Number -> stack[sp++] = token.value
                RpnToken.Variable -> stack[sp++] = x
                is RpnToken.Operator -> {
                    when (token.op) {
                        Op.NEG -> {
                            if (sp < 1) return Double.NaN
                            stack[sp - 1] = -stack[sp - 1]
                        }
                        Op.ADD -> {
                            if (sp < 2) return Double.NaN
                            val b = stack[--sp]
                            stack[sp - 1] += b
                        }
                        Op.SUB -> {
                            if (sp < 2) return Double.NaN
                            val b = stack[--sp]
                            stack[sp - 1] -= b
                        }
                        Op.MUL -> {
                            if (sp < 2) return Double.NaN
                            val b = stack[--sp]
                            stack[sp - 1] *= b
                        }
                        Op.DIV -> {
                            if (sp < 2) return Double.NaN
                            val b = stack[--sp]
                            if (abs(b) < 1e-12) return Double.NaN
                            stack[sp - 1] /= b
                        }
                        Op.POW -> {
                            if (sp < 2) return Double.NaN
                            val b = stack[--sp]
                            val a = stack[sp - 1]
                            val res = a.pow(b)
                            stack[sp - 1] = res
                        }
                    }
                }
                is RpnToken.Function -> {
                    if (sp < 1) return Double.NaN
                    val a = stack[sp - 1]
                    stack[sp - 1] = when (token.name) {
                        "sin" -> sin(a)
                        "cos" -> cos(a)
                        "tan" -> {
                            val c = cos(a)
                            if (abs(c) < 1e-9) Double.NaN else sin(a) / c
                        }
                        "csc" -> {
                            val s = sin(a)
                            if (abs(s) < 1e-9) Double.NaN else 1.0 / s
                        }
                        "sec" -> {
                            val c = cos(a)
                            if (abs(c) < 1e-9) Double.NaN else 1.0 / c
                        }
                        "cot" -> {
                            val s = sin(a)
                            if (abs(s) < 1e-9) Double.NaN else cos(a) / s
                        }
                        "asin" -> if (a in -1.0..1.0) asin(a) else Double.NaN
                        "acos" -> if (a in -1.0..1.0) acos(a) else Double.NaN
                        "atan" -> atan(a)
                        "sinh" -> sinh(a)
                        "cosh" -> cosh(a)
                        "tanh" -> tanh(a)
                        "ln" -> if (a > 0.0) ln(a) else Double.NaN
                        "log", "log10" -> if (a > 0.0) log10(a) else Double.NaN
                        "log2" -> if (a > 0.0) log2(a) else Double.NaN
                        "sqrt" -> if (a >= 0.0) sqrt(a) else Double.NaN
                        "abs" -> abs(a)
                        "exp" -> exp(a)
                        "floor" -> floor(a)
                        "ceil" -> ceil(a)
                        "sign" -> sign(a)
                        else -> Double.NaN
                    }
                }
            }
        }
        if (sp != 1) return Double.NaN
        val result = stack[0]
        return if (result.isFinite()) result else Double.NaN
    }

    fun derivative(x: Double, h: Double = 1e-5): Double {
        val yPlus = evaluate(x + h)
        val yMinus = evaluate(x - h)
        if (!yPlus.isFinite() || !yMinus.isFinite()) return Double.NaN
        val d = (yPlus - yMinus) / (2.0 * h)
        return if (d.isFinite()) d else Double.NaN
    }

    fun secondDerivative(x: Double, h: Double = 1e-4): Double {
        val yPlus = evaluate(x + h)
        val y0 = evaluate(x)
        val yMinus = evaluate(x - h)
        if (!yPlus.isFinite() || !y0.isFinite() || !yMinus.isFinite()) return Double.NaN
        val d2 = (yPlus - 2.0 * y0 + yMinus) / (h * h)
        return if (d2.isFinite()) d2 else Double.NaN
    }

    fun integrateSimpson(a: Double, b: Double, steps: Int = 240): Double {
        if (abs(b - a) < 1e-12) return 0.0
        val reversed = a > b
        val low = minOf(a, b)
        val high = maxOf(a, b)
        val n = if (steps % 2 == 0) steps else steps + 1
        val h = (high - low) / n
        var sum = 0.0
        for (i in 0..n) {
            val x = low + i * h
            val y = evaluate(x)
            if (!y.isFinite()) return Double.NaN
            val weight = when {
                i == 0 || i == n -> 1.0
                i % 2 == 1 -> 4.0
                else -> 2.0
            }
            sum += weight * y
        }
        val integral = sum * h / 3.0
        return if (reversed) -integral else integral
    }

    fun findCriticalPoints(
        xMin: Double,
        xMax: Double,
        samples: Int = 220
    ): List<CriticalPoint> {
        if (xMax <= xMin) return emptyList()
        val results = mutableListOf<CriticalPoint>()
        val dx = (xMax - xMin) / samples

        var prevX = xMin
        var prevY = evaluate(prevX)
        var prevDy = derivative(prevX)

        for (i in 1..samples) {
            val currX = xMin + i * dx
            val currY = evaluate(currX)
            val currDy = derivative(currX)

            // Detect roots by sign change or near-zero touch
            if (prevY.isFinite() && currY.isFinite() && abs(currY - prevY) < 10.0 * (xMax - xMin)) {
                if (prevY * currY <= 0.0) {
                    val rootX = bisect(prevX, currX) { evaluate(it) }
                    val rootY = evaluate(rootX)
                    if (rootY.isFinite() && abs(rootY) < 1e-2) {
                        addUniquePoint(results, CriticalPoint(rootX, 0.0, CriticalPointType.ROOT))
                    }
                }
            }

            // Detect local extrema by sign change in f'(x)
            if (prevDy.isFinite() && currDy.isFinite() && prevDy * currDy <= 0.0) {
                val extX = bisect(prevX, currX) { derivative(it) }
                val extY = evaluate(extX)
                val d2 = secondDerivative(extX)
                if (extY.isFinite() && d2.isFinite() && abs(d2) > 1e-4) {
                    val type = if (d2 < 0.0) CriticalPointType.LOCAL_MAX else CriticalPointType.LOCAL_MIN
                    addUniquePoint(results, CriticalPoint(extX, extY, type))
                }
            }

            prevX = currX
            prevY = currY
            prevDy = currDy
        }

        return results.take(18)
    }

    private fun addUniquePoint(list: MutableList<CriticalPoint>, candidate: CriticalPoint) {
        val exists = list.any {
            it.type == candidate.type && abs(it.x - candidate.x) < 1e-2
        }
        if (!exists) {
            list.add(candidate)
        }
    }

    private fun bisect(lowInit: Double, highInit: Double, fn: (Double) -> Double): Double {
        var low = lowInit
        var high = highInit
        var fLow = fn(low)
        repeat(24) {
            val mid = 0.5 * (low + high)
            val fMid = fn(mid)
            if (!fMid.isFinite()) return mid
            if (abs(fMid) < 1e-9) return mid
            if (fLow * fMid <= 0.0) {
                high = mid
            } else {
                low = mid
                fLow = fMid
            }
        }
        return 0.5 * (low + high)
    }
}

internal enum class Op(val precedence: Int, val rightAssoc: Boolean = false) {
    ADD(1),
    SUB(1),
    MUL(2),
    DIV(2),
    NEG(3, rightAssoc = true),
    POW(4, rightAssoc = true)
}

internal sealed interface RpnToken {
    data class Number(val value: Double) : RpnToken
    data object Variable : RpnToken
    data class Operator(val op: Op) : RpnToken
    data class Function(val name: String) : RpnToken
}

object MathExpressionEngine {

    private val knownFunctions = setOf(
        "sin", "cos", "tan", "csc", "sec", "cot",
        "asin", "acos", "atan",
        "sinh", "cosh", "tanh",
        "ln", "log", "log10", "log2",
        "sqrt", "abs", "exp", "floor", "ceil", "sign"
    )

    private sealed interface RawToken {
        data class Num(val value: Double) : RawToken
        data object VarX : RawToken
        data class Func(val name: String) : RawToken
        data class OpTok(val symbol: Char) : RawToken
        data object LParen : RawToken
        data object RParen : RawToken
    }

    fun compile(input: String): MathParseResult {
        val cleaned = normalizeExpression(input)
        if (cleaned.isBlank()) {
            return MathParseResult.Error("Expression cannot be empty")
        }

        val rawTokens = tokenize(cleaned)
            ?: return MathParseResult.Error("Invalid characters or number format")

        if (rawTokens.isEmpty()) {
            return MathParseResult.Error("Expression cannot be empty")
        }

        val expanded = insertImplicitMultiplication(rawTokens)
        val rpn = toRpn(expanded)
            ?: return MathParseResult.Error("Mismatched parentheses or syntax error")

        // Quick dry-run evaluation check
        val compiled = CompiledExpression(input.trim(), rpn)
        return MathParseResult.Success(compiled)
    }

    private fun normalizeExpression(raw: String): String {
        var s = raw.trim()
        // Strip leading "y =" or "f(x) =" if pasted from solution
        val eqIdx = s.indexOf('=')
        if (eqIdx != -1) {
            val lhs = s.substring(0, eqIdx).trim().lowercase()
            if (lhs == "y" || lhs == "f(x)" || lhs == "g(x)" || lhs == "h(x)" || lhs == "f'(x)") {
                s = s.substring(eqIdx + 1).trim()
            }
        }
        return s
            .replace("−", "-")
            .replace("–", "-")
            .replace("×", "*")
            .replace("·", "*")
            .replace("÷", "/")
            .replace("**", "^")
            .replace("π", "pi")
            .replace("√", "sqrt")
            .replace("²", "^2")
            .replace("³", "^3")
            .replace("[", "(")
            .replace("]", ")")
            .replace("|", "")
            .lowercase()
    }

    private fun tokenize(input: String): List<RawToken>? {
        val tokens = mutableListOf<RawToken>()
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || c == '.' -> {
                    val start = i
                    var hasDot = false
                    while (i < input.length && (input[i].isDigit() || (input[i] == '.' && !hasDot))) {
                        if (input[i] == '.') hasDot = true
                        i++
                    }
                    // Support scientific notation like 1e-3
                    if (i < input.length && input[i] == 'e' &&
                        i + 1 < input.length && (input[i + 1].isDigit() || input[i + 1] == '+' || input[i + 1] == '-')
                    ) {
                        val expStart = i
                        i++
                        if (i < input.length && (input[i] == '+' || input[i] == '-')) i++
                        val digitStart = i
                        while (i < input.length && input[i].isDigit()) i++
                        if (i == digitStart) {
                            i = expStart
                        }
                    }
                    val num = input.substring(start, i).toDoubleOrNull() ?: return null
                    tokens.add(RawToken.Num(num))
                }
                c.isLetter() -> {
                    val start = i
                    while (i < input.length && (input[i].isLetter() || input[i].isDigit())) {
                        i++
                    }
                    val ident = input.substring(start, i)
                    when {
                        ident == "x" || ident == "t" -> tokens.add(RawToken.VarX)
                        ident == "pi" -> tokens.add(RawToken.Num(PI))
                        ident == "e" -> tokens.add(RawToken.Num(Math.E))
                        ident in knownFunctions -> tokens.add(RawToken.Func(ident))
                        else -> {
                            // Try splitting e.g. "xsin" or "ex"
                            if (!trySplitIdentifier(ident, tokens)) return null
                        }
                    }
                }
                c == '(' -> {
                    tokens.add(RawToken.LParen)
                    i++
                }
                c == ')' -> {
                    tokens.add(RawToken.RParen)
                    i++
                }
                c in charArrayOf('+', '-', '*', '/', '^') -> {
                    tokens.add(RawToken.OpTok(c))
                    i++
                }
                else -> return null
            }
        }
        return tokens
    }

    private fun trySplitIdentifier(ident: String, out: MutableList<RawToken>): Boolean {
        var idx = 0
        while (idx < ident.length) {
            val remaining = ident.substring(idx)
            val matchedFn = knownFunctions
                .sortedByDescending { it.length }
                .firstOrNull { remaining.startsWith(it) }
            when {
                matchedFn != null -> {
                    out.add(RawToken.Func(matchedFn))
                    idx += matchedFn.length
                }
                remaining.startsWith("pi") -> {
                    out.add(RawToken.Num(PI))
                    idx += 2
                }
                remaining[0] == 'x' || remaining[0] == 't' -> {
                    out.add(RawToken.VarX)
                    idx++
                }
                remaining[0] == 'e' -> {
                    out.add(RawToken.Num(Math.E))
                    idx++
                }
                else -> return false
            }
        }
        return true
    }

    private fun insertImplicitMultiplication(tokens: List<RawToken>): List<RawToken> {
        val result = mutableListOf<RawToken>()
        for (i in tokens.indices) {
            val curr = tokens[i]
            if (i > 0) {
                val prev = tokens[i - 1]
                val prevIsValue = prev is RawToken.Num || prev is RawToken.VarX || prev is RawToken.RParen
                val currStartsValue = curr is RawToken.Num || curr is RawToken.VarX || curr is RawToken.Func || curr is RawToken.LParen
                if (prevIsValue && currStartsValue) {
                    result.add(RawToken.OpTok('*'))
                }
            }
            result.add(curr)
        }
        return result
    }

    private sealed interface StackItem {
        data class OpItem(val op: Op) : StackItem
        data class FuncItem(val name: String) : StackItem
        data object LParenItem : StackItem
    }

    private fun toRpn(tokens: List<RawToken>): List<RpnToken>? {
        val output = mutableListOf<RpnToken>()
        val ops = ArrayDeque<StackItem>()
        var expectUnary = true

        for (token in tokens) {
            when (token) {
                is RawToken.Num -> {
                    output.add(RpnToken.Number(token.value))
                    expectUnary = false
                }
                RawToken.VarX -> {
                    output.add(RpnToken.Variable)
                    expectUnary = false
                }
                is RawToken.Func -> {
                    ops.addLast(StackItem.FuncItem(token.name))
                    expectUnary = true
                }
                RawToken.LParen -> {
                    ops.addLast(StackItem.LParenItem)
                    expectUnary = true
                }
                RawToken.RParen -> {
                    var foundLParen = false
                    while (ops.isNotEmpty()) {
                        val top = ops.removeLast()
                        if (top is StackItem.LParenItem) {
                            foundLParen = true
                            break
                        } else if (top is StackItem.OpItem) {
                            output.add(RpnToken.Operator(top.op))
                        } else if (top is StackItem.FuncItem) {
                            output.add(RpnToken.Function(top.name))
                        }
                    }
                    if (!foundLParen) return null
                    if (ops.lastOrNull() is StackItem.FuncItem) {
                        val fn = ops.removeLast() as StackItem.FuncItem
                        output.add(RpnToken.Function(fn.name))
                    }
                    expectUnary = false
                }
                is RawToken.OpTok -> {
                    if (expectUnary) {
                        when (token.symbol) {
                            '-' -> ops.addLast(StackItem.OpItem(Op.NEG))
                            '+' -> Unit // unary plus is a no-op
                            else -> return null
                        }
                    } else {
                        val op = when (token.symbol) {
                            '+' -> Op.ADD
                            '-' -> Op.SUB
                            '*' -> Op.MUL
                            '/' -> Op.DIV
                            '^' -> Op.POW
                            else -> return null
                        }
                        while (ops.isNotEmpty()) {
                            val top = ops.last()
                            if (top is StackItem.OpItem) {
                                val higher = (!op.rightAssoc && top.op.precedence >= op.precedence) ||
                                    (op.rightAssoc && top.op.precedence > op.precedence)
                                if (higher) {
                                    ops.removeLast()
                                    output.add(RpnToken.Operator(top.op))
                                } else break
                            } else if (top is StackItem.FuncItem) {
                                ops.removeLast()
                                output.add(RpnToken.Function(top.name))
                            } else {
                                break
                            }
                        }
                        ops.addLast(StackItem.OpItem(op))
                        expectUnary = true
                    }
                }
            }
        }

        if (expectUnary) return null

        while (ops.isNotEmpty()) {
            when (val top = ops.removeLast()) {
                is StackItem.LParenItem -> return null
                is StackItem.OpItem -> output.add(RpnToken.Operator(top.op))
                is StackItem.FuncItem -> output.add(RpnToken.Function(top.name))
            }
        }
        return output
    }
}
