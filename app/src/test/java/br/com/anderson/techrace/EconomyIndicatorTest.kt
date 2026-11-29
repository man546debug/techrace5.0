package br.com.anderson.techrace

import org.junit.Assert.*
import org.junit.Test

class EconomyIndicatorTest {
    @Test fun demandUsesPulseAndRpmWithFixedScale() {
        val a = EconomyIndicator().update(2500.0, 3.0, 0).demand!!
        val b = EconomyIndicator().update(5000.0, 3.0, 0).demand!!
        val c = EconomyIndicator().update(2500.0, 6.0, 0).demand!!
        assertEquals(a * 2, b, .00001)
        assertEquals(b, c, .00001)
        assertEquals(1.0, EconomyIndicator().update(8000.0, 20.0, 0).demand!!, .00001)
        assertEquals("BAIXA DEMANDA", EconomyIndicator().update(2500.0, 3.0, 0).label)
        assertEquals("ALTA DEMANDA", EconomyIndicator().update(6000.0, 6.0, 0).label)
    }
    @Test fun invalidAndStoppedEngineDoNotSuggestEconomy() {
        val indicator = EconomyIndicator()
        assertNull(indicator.update(Double.NaN, 3.0, 0).demand)
        assertNull(indicator.update(2500.0, -1.0, 1).demand)
        assertNull(indicator.update(0.0, 3.0, 2).demand)
        assertEquals("MOTOR PARADO", indicator.update(0.0, 3.0, 3).label)
        // Zero pulse is a valid low-demand indication; it does not claim verified fuel cut.
        assertEquals(0.0, indicator.update(2500.0, 0.0, 4).demand!!, .00001)
    }
    @Test fun smoothingDependsOnElapsedTimeAndResetsAfterGap() {
        val indicator = EconomyIndicator()
        val low = indicator.update(2500.0, 3.0, 0).demand!!
        val transition = indicator.update(6000.0, 6.0, 100).demand!!
        assertTrue(transition > low && transition < .9)
        assertEquals(.9, indicator.update(6000.0, 6.0, 5000).demand!!, .00001)
        indicator.reset()
        assertEquals(low, indicator.update(2500.0, 3.0, 5100).demand!!, .00001)
    }
}
