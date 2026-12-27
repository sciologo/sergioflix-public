package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class TvTargetTest {
    @Test fun distinctProfilesAndModelChecks() {
        val (mu,frame) = TvTarget.profiles("192.168.0.10","192.168.0.11")
        assertEquals("host",mu.bluetoothKey)
        assertNotEquals(mu.bluetoothKey,frame.bluetoothKey)
        assertTrue(mu.matches("UN55MU6100"))
        assertTrue(frame.matches("QN43LS03AAGXZS"))
        assertFalse(mu.matches(frame.model))
        assertFalse(frame.matches(mu.model))
        assertFalse(frame.matches(""))
        assertEquals("192.168.0.11",frame.ip)
    }

    @Test fun singleTvOrBluetoothOnly() {
        assertEquals("UN55MU6100",TvTarget.profiles("192.168.0.10","").single().model)
        assertEquals("QN43LS03AAGXZS",TvTarget.profiles("","192.168.0.11").single().model)
        val offline = TvTarget.profiles("","").single()
        assertFalse(offline.matches(offline.model))
    }
}
