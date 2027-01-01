package ani.dantotsu.settings.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberInputTest {
    private val ports = 0..65535

    @Test
    fun portsInRangeAreAccepted() {
        assertEquals(0, ConnectionRows.parseNumber("0", ports))
        assertEquals(6881, ConnectionRows.parseNumber(" 6881 ", ports))
        assertEquals(65535, ConnectionRows.parseNumber("65535", ports))
    }

    @Test
    fun outOfRangeOrGarbageIsRejected() {
        assertNull(ConnectionRows.parseNumber("65536", ports))
        assertNull(ConnectionRows.parseNumber("-1", ports))
        assertNull(ConnectionRows.parseNumber("", ports))
        assertNull(ConnectionRows.parseNumber("99999999999", ports))
    }
}
