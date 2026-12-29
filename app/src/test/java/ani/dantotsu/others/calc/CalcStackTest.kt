package ani.dantotsu.others.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CalcStackTest {
    private fun typed(keys: String) = CalcStack().apply { keys.forEach(::add) }
    private fun result(keys: String) = typed(keys).apply { evaluate() }.getExpression()

    @Test
    fun `results look like a normal calculator's`() {
        assertEquals("4", result("2+2"))
        assertEquals("0.3", result("0.1+0.2"))
        assertEquals("0.333333333333", result("1/3"))
        assertEquals("1", result("1/3*3"))
        assertEquals("100", result("10*10"))
        assertEquals("0", result("5-5"))
        assertEquals("2.5", result("5/2"))
        assertEquals("10000000000", result("100000*100000"))
    }

    @Test
    fun `multiplying comes first and minus works anywhere`() {
        assertEquals("14", result("2+3*4"))
        assertEquals("-4", result("2-3*2"))
        assertEquals("-2", result("-5+3"))
        assertEquals("-15", result("5*-3"))
        assertEquals("5", result("10-2-3"))
        assertEquals("7", result("1+12/2"))
    }

    @Test
    fun `unfinished or doubled signs do no harm`() {
        assertEquals("5", result("5+"))
        assertEquals("8", result("5*+3"))
        assertEquals("2", result("5*-+-3"))
        assertEquals("1.23", typed("1.2.3").getExpression())
        assertEquals("", result(""))
        assertEquals("0.5", result(".5"))
        assertEquals("3", result("+3"))
    }

    @Test
    fun `the result can be used, and a new number starts over`() {
        val calc = typed("2+2").apply { evaluate() }
        "*3".forEach(calc::add)
        calc.evaluate()
        assertEquals("12", calc.getExpression())
        calc.add('7')
        assertEquals("7", calc.getExpression())
    }

    @Test
    fun `after dividing by zero the next number is typed fresh`() {
        val calc = typed("1/0")
        assertThrows(ArithmeticException::class.java) { calc.evaluate() }
        calc.add('9')
        assertEquals("9", calc.getExpression())
    }

    @Test
    fun `a typed pin stays exactly as typed`() {
        for (pin in listOf("0", "0000", "0123", "1234", "00070", "9".repeat(20))) {
            assertEquals(pin, typed(pin).getExpression())
            val afterResult = typed("6+1").apply { evaluate() }
            pin.forEach(afterResult::add)
            assertEquals(pin, afterResult.getExpression())
        }
    }
}
