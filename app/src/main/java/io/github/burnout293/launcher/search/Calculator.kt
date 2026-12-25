package io.github.burnout293.launcher.search

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Works out "12,5*4" or "(3+4)×2" typed in the search field. */
object Calculator {
    private val SHAPE = Regex("""[\d\s+\-−*/x×÷().,%^]+""")
    private val TOKEN = Regex("""\d+(?:\.\d+)?|\.\d+|[+\-*/%()^]""")

    /** Null when [text] is not a complete calculation. */
    fun evaluate(text: String): String? {
        if (!SHAPE.matches(text)) return null
        val clean = text.replace(',', '.').replace('x', '*').replace('×', '*').replace('÷', '/').replace('−', '-').filterNot(Char::isWhitespace)
        val tokens = TOKEN.findAll(clean).map { it.value }.toList()
        if (tokens.joinToString("") != clean || tokens.count { it.first().isDigit() || it.first() == '.' } < 2) return null
        return try {
            val reader = Reader(tokens)
            val value = reader.sum()
            if (reader.finished) format(value) else null
        } catch (_: ArithmeticException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    private class Reader(private val tokens: List<String>) {
        private var at = 0
        val finished: Boolean get() = at == tokens.size

        fun sum(): BigDecimal {
            var value = product()
            while (at < tokens.size && tokens[at] in "+-") {
                val plus = tokens[at++] == "+"
                val next = product()
                value = if (plus) value + next else value - next
            }
            return value
        }

        private fun product(): BigDecimal {
            var value = power()
            while (at < tokens.size && tokens[at] in "*/%") {
                val sign = tokens[at++]
                val next = power()
                value = when (sign) {
                    "*" -> value.multiply(next, PRECISION)
                    "/" -> value.divide(next, PRECISION)
                    else -> value.remainder(next)
                }
            }
            return value
        }

        private fun power(): BigDecimal {
            val base = atom()
            if (at >= tokens.size || tokens[at] != "^") return base
            at++
            val exponent = power().intValueExact()
            if (exponent !in 0..999) throw ArithmeticException("Exponent")
            return base.pow(exponent, PRECISION)
        }

        private fun atom(): BigDecimal {
            val token = tokens[at++]
            return when (token) {
                "-" -> atom().negate()
                "(" -> sum().also { if (tokens[at++] != ")") throw NumberFormatException("Parenthesis") }
                else -> BigDecimal(token)
            }
        }
    }

    private fun format(value: BigDecimal): String {
        val symbols = DecimalFormatSymbols(Locale.FRENCH).apply { groupingSeparator = '\u202f' }
        return DecimalFormat("#,##0.########", symbols).format(value.setScale(8, RoundingMode.HALF_UP))
    }

    private val PRECISION = MathContext.DECIMAL64
}
