package ani.dantotsu.others.calc

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** What is typed into the calculator, and what it comes to. Typed digits are never changed: they may be the PIN. */
class CalcStack {
    private var expression = ""
    private var showsResult = false

    fun getExpression(): String = expression

    fun add(c: Char) {
        val operator = c in OPERATORS
        // A new number after a result starts over; an operator goes on with the result.
        if (showsResult && !operator) expression = ""
        showsResult = false
        if (expression.length >= MAX_LENGTH) return
        if (operator) {
            // "5×-3" is a negative number; any other second operator replaces the first.
            val negative = c == '-' && expression.lastOrNull().let { it == '*' || it == '/' }
            if (!negative) expression = expression.trimEnd { it in OPERATORS }
            if (expression.isEmpty() && c != '-') expression = "0"
        } else if (c == '.' && '.' in expression.takeLastWhile { it !in OPERATORS }) return
        expression += c
    }

    fun clear() {
        expression = ""
        showsResult = false
    }

    fun remove() {
        if (showsResult) clear() else expression = expression.dropLast(1)
    }

    /** Puts the result in place of what was typed. Throws when there is none, as for 1÷0; the next key then starts over. */
    fun evaluate() {
        val typed = expression.trimEnd { it in OPERATORS || it == '.' }
        showsResult = true
        if (typed.isEmpty()) {
            expression = ""
            return
        }
        expression = try {
            format(calculate(typed))
        } catch (e: ArithmeticException) {
            expression = ""
            throw e
        }
    }

    private fun calculate(typed: String): BigDecimal {
        var sum = BigDecimal.ZERO
        var product: BigDecimal? = null
        var operator = '+'
        TOKEN.findAll(typed).forEach { token ->
            val number = token.groupValues[2].toBigDecimal()
            if (token.groupValues[1].isNotEmpty()) operator = token.groupValues[1].single()
            val before = product
            product = when {
                before == null -> if (operator == '-') number.negate() else number
                operator == '*' -> before.multiply(number, PRECISION)
                operator == '/' -> before.divide(number, PRECISION)
                else -> {
                    sum = sum.add(before, PRECISION)
                    if (operator == '-') number.negate() else number
                }
            }
        }
        return sum.add(product ?: BigDecimal.ZERO, PRECISION)
    }

    private fun format(result: BigDecimal): String {
        val rounded = result.round(MathContext(SHOWN_DIGITS, RoundingMode.HALF_UP))
        return if (rounded.signum() == 0) "0" else rounded.stripTrailingZeros().toPlainString()
    }

    private companion object {
        const val OPERATORS = "+-*/"
        const val MAX_LENGTH = 256
        const val SHOWN_DIGITS = 12
        val PRECISION: MathContext = MathContext.DECIMAL128

        /** An operator, then a number that may carry its own minus after × and ÷. */
        val TOKEN = Regex("""(^-|[+*/]|(?<=[\d.])-)?((?:(?<=[*/])-)?(?:\d+\.?\d*|\.\d+))""")
    }
}
