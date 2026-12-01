package br.com.anderson.techrace

import org.junit.Assert.*
import org.junit.Test

class TurboModelTest {
    private val config=TurboConfig(enabled=true)
    private fun run(model:TurboModel,rpm:Double,map:Double,inj:Double,start:Int,end:Int,c:TurboConfig=config):List<TurboModel.Output> =
        (start..end step 250).map { model.update(rpm,map,inj,it.toLong(),c) }
    @Test fun defaultsDisabledAndNoSoundWithoutLoad() {
        assertFalse(TurboConfig().enabled)
        val model=TurboModel()
        assertTrue(run(model,4000.0,400.0,3.0,0,5000).all { it.boost==0.0 && !it.blowOff })
    }
    @Test fun idleNeverSpoolsEvenWithHighMap() {
        assertTrue(run(TurboModel(),850.0,950.0,5.0,0,5000).all { it.boost==0.0 && !it.blowOff })
    }
    @Test fun lagIsProgressiveAndLoadAffectsIntensity() {
        val low=run(TurboModel(),4000.0,800.0,4.0,0,5000)
        val high=run(TurboModel(),4000.0,990.0,9.0,0,5000)
        assertTrue(high.last().boost>low.last().boost)
        assertTrue(high[3].boost<high.last().boost)
        assertTrue(high.all { it.boost in 0.0..100.0 && it.pitch in .5..2.0 })
    }
    @Test fun oneRpmSpikeDoesNotChangeSound() {
        val model=TurboModel(); val reference=TurboModel()
        run(model,2200.0,900.0,5.0,0,2000); run(reference,2200.0,900.0,5.0,0,2000)
        val bad=model.update(7500.0,900.0,5.0,2250,config)
        val good=reference.update(2200.0,900.0,5.0,2250,config)
        assertEquals(good.boost,bad.boost,.00001); assertFalse(bad.blowOff)
    }
    @Test fun isolatedMapDipDoesNotFireButInjectionAndMapLiftFireImmediately() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertFalse(model.update(4000.0,300.0,8.0,3250,config).blowOff)
        assertFalse(model.update(4000.0,980.0,8.0,3500,config).blowOff)
        assertFalse(model.update(4000.0,980.0,8.0,3750,config).blowOff)
        assertTrue(model.update(3800.0,300.0,1.0,4000,config).blowOff)
        assertFalse(model.update(3700.0,280.0,1.0,4250,config).blowOff)
        assertTrue(run(model,3500.0,280.0,1.0,4500,6000).none { it.blowOff })
    }
    @Test fun shortLoadCannotArmValve() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,500)
        assertTrue(run(model,3500.0,250.0,1.0,750,2000).none { it.blowOff })
    }
    @Test fun cooldownBlocksSecondLiftUntilRearmed() {
        val c=config.copy(cooldownMs=5000,fillMs=200)
        val model=TurboModel(); run(model,4500.0,990.0,9.0,0,3000,c)
        assertTrue(run(model,4200.0,250.0,1.0,3250,4000,c).any { it.blowOff })
        run(model,4500.0,990.0,9.0,4250,6000,c)
        assertTrue(run(model,4200.0,250.0,1.0,6250,7000,c).none { it.blowOff })
    }
    @Test fun lostOrInvalidSamplesResetAndRequireFreshTrend() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        val invalid=model.update(Double.NaN,980.0,8.0,3250,config)
        assertEquals(0.0,invalid.boost,0.0)
        assertEquals(0.0,model.update(4000.0,980.0,8.0,3500,config).boost,0.0)
        assertFalse(model.update(4000.0,200.0,1.0,3750,config).blowOff)
        model.reset(); assertEquals(0.0,model.turboVirtualBoost,0.0)
    }
    @Test fun staleGapOrBackwardClockDoesNotReusePressureOrArmState() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertEquals(0.0,model.update(4000.0,200.0,1.0,9000,config).boost,0.0)
        assertFalse(model.update(4000.0,200.0,1.0,1000,config).blowOff)
    }
    @Test fun disablingAndFuelCutDoNotCreateFalseRelief() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertEquals(0.0,model.update(4000.0,980.0,8.0,3250,config.copy(enabled=false)).boost,0.0)
        assertTrue(run(model,4000.0,980.0,0.0,3500,5000).all { it.boost==0.0 && !it.blowOff })
    }
    @Test fun slowerFillProducesMoreLagAndDecayIsGradual() {
        val fast=run(TurboModel(),4000.0,980.0,8.0,0,1500,config.copy(fillMs=200)).last()
        val model=TurboModel(); val slow=run(model,4000.0,980.0,8.0,0,1500,config.copy(fillMs=2000)).last()
        assertTrue(fast.boost>slow.boost)
        val released=run(model,3000.0,300.0,0.0,1750,2250,config.copy(valve=false)).last()
        assertTrue(released.boost>0 && released.boost<slow.boost)
    }
    @Test fun calibrationIsSimulatorOnlyAndDoesNotMutateData() {
        val c=config.copy(mapZeroVolts=.2,map1000Volts=2.2)
        assertEquals(750.0,c.mapEstimate(1.7),.0001)
        assertEquals(0.0,c.mapEstimate(.1),0.0)
    }
    @Test fun zeroIntensityProducesNoVirtualBoost() {
        assertTrue(run(TurboModel(),4500.0,990.0,9.0,0,5000,config.copy(intensity=0)).all { it.boost == 0.0 && !it.blowOff })
    }

    @Test fun isolatedInjectionDipDoesNotFireValve() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertFalse(model.update(4000.0,980.0,1.0,3250,config).blowOff)
        assertFalse(model.update(4000.0,980.0,8.0,3500,config).blowOff)
    }
    @Test fun fuelCutWithLaggingMapIsConfirmedBySecondInjectionSample() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertFalse(model.update(4000.0,980.0,0.0,3250,config).blowOff)
        val lift=model.update(4000.0,980.0,0.0,3500,config)
        assertTrue(lift.blowOff); assertTrue(lift.lifting)
        assertFalse(model.update(4000.0,980.0,0.0,3750,config).blowOff)
    }
    @Test fun steadyAccelerationCanKeepWhistlingBeyondTheEightSecondPreview() {
        val model=TurboModel()
        val readings=run(model,4000.0,980.0,8.0,0,20000)
        assertTrue(readings.last().boost>20.0)
        assertFalse(readings.last().lifting)
        assertTrue(readings.none { it.blowOff })
        val lift=model.update(3800.0,300.0,1.0,20250,config)
        assertTrue(lift.blowOff); assertTrue(lift.lifting)
    }
    @Test fun smallInjectionVariationUnderLoadDoesNotRelease() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertFalse(model.update(4000.0,960.0,7.0,3250,config).blowOff)
        assertFalse(model.update(4000.0,980.0,7.5,3500,config).blowOff)
    }
    @Test fun openingThrottleAgainClearsLiftLatchAndRearmsForNextRelease() {
        val model=TurboModel(); run(model,4000.0,980.0,8.0,0,3000)
        assertTrue(model.update(3800.0,300.0,1.0,3250,config).blowOff)
        run(model,3500.0,300.0,1.0,3500,4250)
        val again=run(model,4000.0,980.0,8.0,4500,7500)
        assertFalse(again.last().lifting); assertTrue(again.last().boost>20)
        assertTrue(model.update(3800.0,300.0,1.0,7750,config).blowOff)
    }

}
