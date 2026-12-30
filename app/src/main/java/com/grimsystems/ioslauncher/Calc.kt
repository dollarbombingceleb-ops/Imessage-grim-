package com.grimsystems.ioslauncher

import java.math.BigDecimal
import java.math.MathContext

/** Calculator logic: the expression is a string such as "2+3×4", with normal operator precedence. */
private const val OPS = "+−×÷"
private val MC = MathContext.DECIMAL64

private fun lastNumberStart(e: String): Int = e.indexOfLast { it in OPS } + 1

fun press(expression: String, key: String): String {
    var e = if (expression == "Error") "0" else expression
    val start = lastNumberStart(e)
    val last = e.substring(start)
    return when {
        key == "C" -> "0"
        key == "⌫" -> e.dropLast(1).ifEmpty { "0" }
        key == "=" -> evaluate(e)
        key == "." -> if ('.' in last) e else if (last.isEmpty() || last == "-") e + "0." else "$e."
        key == "±" -> if (last.isEmpty()) e else e.substring(0, start) + if (last.startsWith("-")) last.drop(1) else "-$last"
        key == "%" -> last.toBigDecimalOrNull()?.let { e.substring(0, start) + it.divide(BigDecimal(100), MC).toPlainString() } ?: e
        key.single() in OPS -> {
            if (e.last() in OPS) e = e.dropLast(1)
            e + key
        }
        else -> when (last) { "0" -> e.dropLast(1) + key; "-0" -> e.dropLast(1) + key; else -> e + key }
    }
}

fun evaluate(expression: String): String {
    val tokens = Regex("-?\\d+(\\.\\d*)?(E[+-]?\\d+)?|[+−×÷]").findAll(expression).map { it.value }.toList()
    if (tokens.isEmpty()) return "0"
    val terms = ArrayList<BigDecimal>()
    var value = tokens[0].toBigDecimalOrNull() ?: return "Error"
    var i = 1
    while (i + 1 < tokens.size) {
        val op = tokens[i]
        val next = tokens[i + 1].toBigDecimalOrNull() ?: return "Error"
        when (op) {
            "×" -> value = value.multiply(next, MC)
            "÷" -> { if (next.signum() == 0) return "Error"; value = value.divide(next, MC) }
            "+" -> { terms.add(value); value = next }
            "−" -> { terms.add(value); value = next.negate() }
            else -> return "Error"
        }
        i += 2
    }
    val total = terms.fold(value) { a, b -> a.add(b, MC) }
    return if (total.signum() == 0) "0" else total.stripTrailingZeros().toPlainString()
}
