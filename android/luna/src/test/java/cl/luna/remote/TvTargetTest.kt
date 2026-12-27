package cl.luna.remote

import org.junit.Assert.*
import org.junit.Test

class TvTargetTest {
    @Test fun muNeedsWifiAndBluetoothEvenAfterChangingFromFrame() {
        assertEquals(LinkState.PARTIAL, LinkState.resolve(null,false,false,false,false))
        assertEquals(LinkState.PARTIAL, LinkState.resolve(true,false,true,false,false))
        assertEquals(LinkState.READY, LinkState.resolve(true,false,false,true,false))
        assertEquals(LinkState.PARTIAL, LinkState.resolve(false,false,false,true,false))
        assertEquals(LinkState.OFFLINE, LinkState.resolve(false,false,false,false,false))
    }

    @Test fun frameNeedsAnAuthorizedChannelButBluetoothIsOptional() {
        assertEquals(LinkState.PARTIAL, LinkState.resolve(true,true,false,true,false))
        assertEquals(LinkState.READY, LinkState.resolve(true,true,true,false,false))
        assertEquals(LinkState.PARTIAL, LinkState.resolve(true,true,true,false,true))
        assertEquals(LinkState.READY, LinkState.resolve(true,true,true,true,true))
        assertEquals(LinkState.OFFLINE, LinkState.resolve(false,true,false,false,false))
    }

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
