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
    @Test fun rpmSpikeMustRemainHighForStrictlyMoreThanOneSecond() {
        val alarm = ThresholdAlarm(200.0, holdMs = 1000L)
        assertFalse(alarm.update(5100.0, true, 5000.0, 0))
        assertFalse(alarm.update(5200.0, true, 5000.0, 500))
        assertFalse(alarm.update(5300.0, true, 5000.0, 1000))
        assertTrue(alarm.update(5400.0, true, 5000.0, 1001))
        assertFalse(alarm.update(6000.0, true, 5000.0, 1500))
    }

    @Test fun separateSpikesAndEqualityDoNotAccumulateHoldTime() {
        val alarm = ThresholdAlarm(200.0, holdMs = 1000L)
        assertFalse(alarm.update(6000.0, true, 5000.0, 0))
        assertFalse(alarm.update(3000.0, true, 5000.0, 250))
        assertFalse(alarm.update(6000.0, true, 5000.0, 500))
        assertFalse(alarm.update(5000.0, true, 5000.0, 1250))
        assertFalse(alarm.update(6000.0, true, 5000.0, 1500))
        assertFalse(alarm.update(6000.0, true, 5000.0, 2500))
        assertTrue(alarm.update(6000.0, true, 5000.0, 2750))
    }

    @Test fun failedReadingAndLongGapsRestartConfirmationWithoutReplayingLatchedAlarm() {
        val alarm = ThresholdAlarm(200.0, holdMs = 1000L)
        assertFalse(alarm.update(6000.0, true, 5000.0, 0))
        alarm.invalidatePending()
        assertFalse(alarm.update(6000.0, true, 5000.0, 1200))
        assertFalse(alarm.update(6000.0, true, 5000.0, 6000))
        assertTrue(alarm.update(6000.0, true, 5000.0, 7100))
        alarm.invalidatePending()
        assertFalse(alarm.update(6000.0, true, 5000.0, 9000))
        assertFalse(alarm.update(4800.0, true, 5000.0, 9100))
        assertFalse(alarm.update(6000.0, true, 5000.0, 9200))
        assertTrue(alarm.update(6000.0, true, 5000.0, 10300))
    }

    @Test fun invalidSamplesDisableAndResetCannotReusePreviousHoldTime() {
        val alarm = ThresholdAlarm(200.0, holdMs = 1000L)
        assertFalse(alarm.update(6000.0, true, 5000.0, 0))
        assertFalse(alarm.update(null, true, 5000.0, 800))
        assertFalse(alarm.update(6000.0, true, 5000.0, 1200))
        assertFalse(alarm.update(6000.0, false, 5000.0, 2300))
        assertFalse(alarm.update(6000.0, true, 5000.0, 2400))
        alarm.reset()
        assertFalse(alarm.update(6000.0, true, 5000.0, 3600))
        assertFalse(alarm.update(6000.0, true, 5000.0, 100)) // backwards clock
        assertTrue(alarm.update(6000.0, true, 5000.0, 1200))
    }

    @Test fun temperatureRepeatsAtOneMinuteAndNeverBeforeIt() {
        val alarm = ThresholdAlarm(3.0, repeatMs = 60000)
        assertTrue(alarm.update(101.0,true,100.0,0))
        for (time in 250L..59750L step 250) assertFalse(alarm.update(110.0,true,100.0,time))
        assertTrue(alarm.update(110.0,true,100.0,60000))
        assertFalse(alarm.update(110.0,true,100.0,60001))
        assertTrue(alarm.update(110.0,true,100.0,120000))
    }
    @Test fun temperatureDoesNotRepeatAtOrBelowLimitAndKeepsHysteresis() {
        val alarm = ThresholdAlarm(3.0, repeatMs = 60000)
        assertTrue(alarm.update(101.0,true,100.0,0))
        assertFalse(alarm.update(100.0,true,100.0,60000))
        assertFalse(alarm.update(98.0,true,100.0,61000))
        assertTrue(alarm.update(101.0,true,100.0,62000))
        assertFalse(alarm.update(97.0,true,100.0,63000))
        assertTrue(alarm.update(101.0,true,100.0,64000))
    }
    @Test fun disablingInvalidReadAndResetCancelTemperatureRepeatState() {
        val alarm = ThresholdAlarm(3.0, repeatMs = 60000)
        assertTrue(alarm.update(101.0,true,100.0,0))
        assertFalse(alarm.update(110.0,false,100.0,60000))
        assertFalse(alarm.update(null,true,100.0,120000))
        assertTrue(alarm.update(110.0,true,100.0,130000))
        alarm.reset()
        assertFalse(alarm.update(90.0,true,100.0,190000))
    }
    @Test fun backwardClockCannotCauseRepeatFlood() {
        val alarm = ThresholdAlarm(3.0, repeatMs = 60000)
        assertTrue(alarm.update(101.0,true,100.0,100000))
        assertFalse(alarm.update(101.0,true,100.0,100))
        assertFalse(alarm.update(101.0,true,100.0,60099))
        assertTrue(alarm.update(101.0,true,100.0,60100))
    }

}
