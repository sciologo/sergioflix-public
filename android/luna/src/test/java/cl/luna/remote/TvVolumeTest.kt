package cl.luna.remote

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class TvVolumeTest {
    private fun level(n: Int) = "<CurrentVolume>$n</CurrentVolume>"

    @Test fun oneStepEachWayAndReadBack() {
        for ((key,target) in listOf(Hid.QUIETER to 31,Hid.LOUDER to 33)) {
            val calls = mutableListOf<String>()
            val result = TvVolume.change(key) { action,xml ->
                calls.add(action)
                if (action == "SetVolume") assertEquals("<DesiredVolume>$target</DesiredVolume>",xml)
                level(if (calls.size == 1) 32 else target)
            }
            assertEquals(listOf("GetVolume","SetVolume","GetVolume"),calls)
            assertEquals("Volumen $target",result)
        }
    }

    @Test fun limitsDoNotSendWrites() {
        for ((key,n) in listOf(Hid.QUIETER to 0,Hid.LOUDER to 100)) {
            assertEquals("Volumen $n",TvVolume.change(key) { action,_ ->
                assertEquals("GetVolume",action)
                level(n)
            })
        }
    }

    @Test fun doNotGuessMissingState() {
        for (response in listOf("",level(110),"<CurrentVolume>-1</CurrentVolume>")) {
            assertThrows(IOException::class.java) {
                TvVolume.change(Hid.LOUDER) { action,_ ->
                    assertEquals("GetVolume",action)
                    response
                }
            }
        }
    }

    @Test fun reportActualValue() {
        assertEquals("Volumen 32",TvVolume.change(Hid.LOUDER) { _,_ -> level(32) })
    }

    @Test fun quickTapsAreGroupedWithoutCrossingMute() {
        val queue = java.util.ArrayDeque(listOf(Hid.LOUDER,Hid.LOUDER,Hid.MUTE,Hid.QUIETER))
        val steps = TvVolume.takeSteps(Hid.LOUDER,queue)
        assertEquals(3,steps)
        assertEquals(listOf(Hid.MUTE,Hid.QUIETER),queue.toList())
        TvVolume.change(Hid.LOUDER,steps) { action, xml ->
            if (action == "SetVolume") assertEquals("<DesiredVolume>100</DesiredVolume>",xml)
            level(98)
        }
        TvVolume.change(Hid.QUIETER,steps) { action, xml ->
            if (action == "SetVolume") assertEquals("<DesiredVolume>29</DesiredVolume>",xml)
            level(32)
        }
    }

    @Test fun muteAndRestore() {
        var muted = 0
        val request = { action: String, xml: String ->
            if (action == "SetMute") {
                muted = 1 - muted
                assertEquals("<DesiredMute>$muted</DesiredMute>",xml)
            }
            "<CurrentMute>$muted</CurrentMute>"
        }
        assertEquals("Silencio activado",TvVolume.change(Hid.MUTE,request = request))
        assertEquals("Sonido activado",TvVolume.change(Hid.MUTE,request = request))
    }
}
