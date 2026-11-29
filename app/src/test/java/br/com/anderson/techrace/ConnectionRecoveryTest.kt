package br.com.anderson.techrace

import org.junit.Assert.*
import org.junit.Test

class ConnectionRecoveryTest {
    private val usb = ConnectionTarget("usb", 0x0403, 0x6001)
    @Test fun recoveryNeedsAPreviouslySelectedTargetAndSerializesAttempts() {
        val recovery = ConnectionRecovery()
        recovery.lost()
        assertFalse(recovery.beginAttempt())
        recovery.connected(usb)
        recovery.lost()
        assertTrue(recovery.beginAttempt())
        assertFalse(recovery.beginAttempt())
        assertEquals(usb, recovery.target)
        recovery.failed()
        assertTrue(recovery.beginAttempt())
    }
    @Test fun repeatedAdapterOpensWithoutValidEcuDataDoNotResetBackoff() {
        val recovery = ConnectionRecovery()
        recovery.restore(usb)
        assertEquals(1000L, recovery.delayMs())
        for (expected in listOf(2000L, 5000L, 10000L, 30000L, 30000L)) {
            assertTrue(recovery.beginAttempt())
            recovery.connected(usb)
            recovery.lost()
            assertEquals(expected, recovery.delayMs())
        }
        recovery.healthy()
        assertEquals(1000L, recovery.delayMs())
    }
    @Test fun manualStopOrPermissionDenialStopsAutomaticRetry() {
        val recovery = ConnectionRecovery()
        recovery.restore(usb)
        recovery.beginAttempt()
        recovery.stop()
        recovery.lost()
        assertFalse(recovery.beginAttempt())
        assertFalse(recovery.recovering)
        assertFalse(recovery.inFlight)
    }
    @Test fun bluetoothRestoresOnlyTheSelectedAddress() {
        val recovery = ConnectionRecovery()
        val bt = ConnectionTarget("bluetooth", address = "00:11:22:33:44:55")
        recovery.restore(bt)
        assertTrue(recovery.beginAttempt())
        assertEquals(bt, recovery.target)
    }
}
