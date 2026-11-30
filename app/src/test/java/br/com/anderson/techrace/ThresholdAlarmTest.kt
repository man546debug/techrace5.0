package br.com.anderson.techrace

import org.junit.Assert.*
import org.junit.Test

class ThresholdAlarmTest {
    @Test fun temperatureTriggersOnlyAboveLimitAndRearmsBelowHysteresis() {
        val alarm = ThresholdAlarm(3.0)
        assertFalse(alarm.update(100.0, true, 100.0))
        assertTrue(alarm.update(101.0, true, 100.0))
        repeat(20) { assertFalse(alarm.update(110.0, true, 100.0)) }
        assertFalse(alarm.update(99.0, true, 100.0))
        assertFalse(alarm.update(101.0, true, 100.0))
        assertFalse(alarm.update(97.0, true, 100.0))
        assertTrue(alarm.update(101.0, true, 100.0))
    }
    @Test fun rpmRearmsAtTwoHundredBelowLimit() {
        val alarm = ThresholdAlarm(200.0)
        assertTrue(alarm.update(6100.0, true, 6000.0))
        assertFalse(alarm.update(5900.0, true, 6000.0))
        assertFalse(alarm.update(6200.0, true, 6000.0))
        assertFalse(alarm.update(5800.0, true, 6000.0))
        assertTrue(alarm.update(6001.0, true, 6000.0))
    }
    @Test fun disabledInvalidAndResetNeverTriggerAndPermitNextValidExcursion() {
        val alarm = ThresholdAlarm(3.0)
        assertFalse(alarm.update(120.0, false, 100.0))
        assertFalse(alarm.update(null, true, 100.0))
        assertFalse(alarm.update(Double.NaN, true, 100.0))
        assertFalse(alarm.update(Double.POSITIVE_INFINITY, true, 100.0))
        assertTrue(alarm.update(101.0, true, 100.0))
        alarm.reset()
        assertTrue(alarm.update(101.0, true, 100.0))
    }
    @Test fun twoAlarmsAreIndependent() {
        val temp = ThresholdAlarm(3.0); val rpm = ThresholdAlarm(200.0)
        assertTrue(temp.update(101.0, true, 100.0))
        assertTrue(rpm.update(6100.0, true, 6000.0))
        assertFalse(temp.update(102.0, true, 100.0))
        assertFalse(rpm.update(6200.0, false, 6000.0))
    }
}
