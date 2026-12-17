package com.scannervan.app

import com.scannervan.app.wifi.wifiChannelFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiChannelTest {
    @Test fun channels24GHz() {
        assertEquals(1, wifiChannelFor(2412))
        assertEquals(6, wifiChannelFor(2437))
        assertEquals(13, wifiChannelFor(2472))
        assertEquals(14, wifiChannelFor(2484))
    }

    @Test fun channels5GHz() {
        assertEquals(36, wifiChannelFor(5180))
        assertEquals(149, wifiChannelFor(5745))
    }

    @Test fun channels6GHz() {
        assertEquals(1, wifiChannelFor(5955))
        assertEquals(5, wifiChannelFor(5975))
    }

    @Test fun unknownFrequency() {
        assertNull(wifiChannelFor(1234))
    }
}
