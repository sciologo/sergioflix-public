package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class LiveTextTest {
    private val live = LiveText()
    private fun drain(): List<Int> = generateSequence { live.next() }
        .flatMap { it.asSequence() }.map { it[2].toInt() }.toList()

    @Test fun appendDeleteAndSearch() {
        live.edit("p",true)
        assertEquals(listOf(19),drain())
        live.edit("pi",true)
        assertEquals(listOf(12),drain())
        live.edit("p",true)
        assertEquals(listOf(Hid.BACKSPACE),drain())
        live.edit("p",true,true)
        assertEquals(listOf(Hid.ENTER),drain())
        assertNull(live.next())
        live.edit("p",true)
        assertEquals(listOf(19),drain())
    }

    @Test fun editInFlight() {
        live.edit("potq floyd",true)
        assertEquals(19,live.next()!!.single()[2].toInt())
        live.edit("pink floyd",true,true)
        assertEquals(listOf(12,17,14,44,9,15,18,28,7,Hid.ENTER),drain())
    }

    @Test fun replaceSuffixOnly() {
        live.edit("pinx floyd",true)
        drain()
        live.edit("pink floyd",true)
        assertEquals(List(7) { Hid.BACKSPACE } + listOf(14,44,9,15,18,28,7),drain())
        live.edit("",true)
        assertEquals(List(10) { Hid.BACKSPACE },drain())
    }

    @Test fun whitespaceAndComposition() {
        live.edit("  ñ ",true)
        assertEquals(listOf(44,44,51,44),drain())
        live.edit("  ñ a\u0301",true)
        assertEquals(listOf(47,4),drain())
        live.edit("  ñ á",true)
        assertNull(live.next())
        live.edit("  ñ ",true)
        assertEquals(listOf(42),drain())
    }

    @Test fun invalidChangesNeverEraseExistingText() {
        live.edit("queen",true)
        drain()
        for (value in listOf("🎥","x".repeat(201),"\u0000","ñ")) {
            assertThrows(IllegalArgumentException::class.java) { live.edit(value,false,true) }
            assertNull(live.next())
        }
        live.edit("queens",true)
        assertEquals(listOf(22),drain())
    }

    @Test fun clearPendingOnDisconnect() {
        live.edit("Karaoke Pink Floyd",true,true)
        live.next()
        live.reset()
        assertFalse(live.submit)
        assertNull(live.next())
        live.edit("a",true)
        assertEquals(listOf(4),drain())
    }

    @Test fun dictationEqualsKeyboard() {
        val query = "Karaoke Pink Floyd"
        live.edit(query,true,true)
        val output = generateSequence { live.next() }.flatten().map { it.toList() }.toList()
        assertEquals(Hid.encode(query,true,true).map { it.toList() },output)
    }
}
