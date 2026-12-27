package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class FrameRemoteTest {
    @Test fun onlyConfiguredFrameUsesItsOwnChannel() {
        val (mu,frame) = TvTarget.profiles("192.168.0.10","192.168.0.11")
        assertFalse(mu.usesFrameRemote("pin"))
        assertFalse(frame.usesFrameRemote(""))
        assertTrue(frame.usesFrameRemote("pin"))
        assertFalse(frame.copy(ip = "").usesFrameRemote("pin"))
    }

    @Test fun tvNavigationNeverSendsTextOrBackspace() {
        assertEquals(FrameKey.UP,FrameKey.navigation(82))
        assertEquals(FrameKey.DOWN,FrameKey.navigation(81))
        assertEquals(FrameKey.LEFT,FrameKey.navigation(80))
        assertEquals(FrameKey.RIGHT,FrameKey.navigation(79))
        assertEquals(FrameKey.ENTER,FrameKey.navigation(Hid.ENTER))
        assertEquals(FrameKey.RETURN,FrameKey.navigation(41))
        assertNull(FrameKey.navigation(Hid.BACKSPACE))
        assertNull(FrameKey.navigation(4))
    }

    @Test fun soundbarReceivesRelativeRemoteKeys() {
        assertEquals(FrameKey.VOLUP,FrameKey.volume(Hid.LOUDER))
        assertEquals(FrameKey.VOLDOWN,FrameKey.volume(Hid.QUIETER))
        assertEquals(FrameKey.MUTE,FrameKey.volume(Hid.MUTE))
        assertNull(FrameKey.volume(0))
        assertEquals("""{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"KEY_VOLDOWN","Option":"false","TypeOfRemote":"SendRemoteKey"}}""",
            FrameKey.VOLDOWN.command())
    }
}
