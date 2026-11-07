package ca.kpu.visitwise.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks which AI server addresses stay on the phone and so need no local network permission. */
class LocalNetworkAccessTest {

    @Test
    fun loopbackAddresses_areOnThisDevice() {
        assertTrue(isOnThisDevice("http://localhost:11434/"))
        assertTrue(isOnThisDevice("http://127.0.0.1:11434/"))
        assertTrue(isOnThisDevice("http://[::1]:11434/"))
    }

    @Test
    fun emulatorHostAndNetworkAddresses_areNot() {
        assertFalse(isOnThisDevice("http://10.0.2.2:11434/"))
        assertFalse(isOnThisDevice("http://192.168.1.20:11434/"))
        assertFalse(isOnThisDevice("not a url"))
    }
}
