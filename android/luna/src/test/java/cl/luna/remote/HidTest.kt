package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class HidTest {
    @Test fun navigationGestures() {
        assertEquals(80, Hid.navigation(-70f, 2f, 170))
        assertEquals(79, Hid.navigation(60f, 10f, 200))
        assertEquals(82, Hid.navigation(3f, -40f, 200))
        assertEquals(81, Hid.navigation(-1f, 25f, 130))
        assertEquals(Hid.ENTER, Hid.navigation(2f, 1f, 120))
        assertEquals(41, Hid.navigation(0f, 1f, 710))
        assertNull(Hid.navigation(14f, 3f, 125))
    }

    @Test fun pacing() {
        val e = Hid.key(8)
        val n = Hid.key(17)
        val tv = Hid.Pace.TV
        assertTrue(tv.rest(e,e) > tv.rest(e,n))
        assertTrue(tv.rest(e,Hid.key(Hid.ENTER)) >= 400)
        assertTrue(Hid.Pace.SLOW.rest(e,n) > tv.rest(e,n))
        assertEquals(44L, Hid.Pace.FAST.press + Hid.Pace.FAST.rest(e,n))
        assertEquals(0L, tv.rest(e,null))
    }

    private fun keys(value: String, spanish: Boolean = true, enter: Boolean = false) =
        Hid.encode(value, spanish, enter).map { it[0].toInt() to it[2].toInt() }

    @Test fun search() {
        assertEquals(listOf(19,12,17,14,44,9,15,18,28,7,40),
            keys("pink floyd", enter = true).map { it.second })
        assertEquals(listOf(20,24,8,8,17),keys("queen").map { it.second })
    }

    @Test fun digitsAndModifiers() {
        assertEquals(listOf(2 to 4,0 to 30,0 to 38,0 to 39),keys("A190"))
        assertEquals(listOf(64 to 20),keys("@"))
        assertEquals(listOf(2 to 31),keys("@",false))
        assertEquals(listOf(0 to 56,2 to 56),keys("-_"))
        assertEquals(listOf(0 to 45,2 to 45),keys("-_",false))
        assertEquals(listOf(0 to 54,0 to 55),keys(",."))
    }

    @Test fun accents() {
        assertEquals(listOf(0 to 51,2 to 51),keys("ñÑ"))
        assertEquals(listOf(0 to 47,0 to 4,2 to 47,0 to 24),keys("áü"))
        assertEquals(keys("canción"), keys("cancio\u0301n"))
    }

    @Test fun noUnexpectedSubmit() {
        assertEquals(keys("abc def"),keys("  abc\r\n\tdef "))
        assertTrue(keys("abc\ndef").none { it.second == Hid.ENTER })
        for (value in listOf(" ", "hola🎵", "a".repeat(201), "a\u0000b"))
            assertThrows(IllegalArgumentException::class.java) { keys(value) }
        assertThrows(IllegalArgumentException::class.java) { keys("ñ",false) }
    }

    @Test fun pointer() {
        assertArrayEquals(byteArrayOf(1,127,-127,-1),Hid.mouse(1,300,-500,-1))
        assertArrayEquals(byteArrayOf(2,0,0,0),Hid.mouse(2))
        assertArrayEquals(ByteArray(4),Hid.mouse())
        assertArrayEquals(ByteArray(8),Hid.key())
    }

    @Test fun descriptorReportSizes() {
        // Comprueba el descriptor HID con independencia del formato de los paquetes.
        var id = 0
        var size = 0
        var count = 0
        var pos = 0
        val bits = mutableMapOf<Int,Int>()
        var depth = 0
        while (pos < Hid.descriptor.size) {
            val item = Hid.descriptor[pos++].toInt() and 255
            if (item == 0xC0) { depth--; continue }
            assertEquals(1, item and 3)
            val value = Hid.descriptor[pos++].toInt() and 255
            when (item) {
                0xA1 -> depth++
                0x85 -> id = value
                0x75 -> size = value
                0x95 -> count = value
                0x81 -> bits[id] = bits.getOrDefault(id,0) + size * count
            }
        }
        assertEquals(0,depth)
        assertEquals(mapOf(Hid.KEYBOARD to 64,Hid.MOUSE to 32),bits)
    }
}
