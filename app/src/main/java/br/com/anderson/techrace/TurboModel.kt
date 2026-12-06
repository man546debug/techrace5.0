package br.com.anderson.techrace

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.abs

/** Acoustic simulation only. Never changes the real sample or writes any ECU byte. */
data class TurboConfig(
    val enabled: Boolean = false, val whistle: Boolean = true, val valve: Boolean = true,
    val whistleVolume: Int = 50, val valveVolume: Int = 50,
    val startRpm: Int = 1500, val minMap: Int = 750, val sensitivity: Int = 50,
    val intensity: Int = 70, val fillMs: Int = 900, val decayMs: Int = 600,
    val cooldownMs: Int = 1500, val model: Int = 0, val indicator: Boolean = false,
    // The protocol exposes MAP volts, not a documented pressure transfer function.
    // User-adjustable endpoints; 0..2.5 V -> 0..1000 mbar is an ESTIMATE until calibrated.
    val mapZeroVolts: Double = 0.0, val map1000Volts: Double = 2.5,
    val mapCalibration: MapCalibration? = null
) {
    fun mapEstimate(volts: Double) = mapCalibration?.pressure(volts) ?: (1000.0 * (volts - mapZeroVolts) /
        (map1000Volts - mapZeroVolts)).coerceIn(0.0, 1200.0)
}

class TurboModel {
    data class Output(val boost: Double, val pitch: Double, val blowOff: Boolean, val lifting: Boolean = false)
    var turboVirtualBoost = 0.0; private set // percent, not pressure
    private val samples = ArrayDeque<DoubleArray>()
    private var lastAt: Long? = null
    private var filteredRpm = 0.0
    private var filteredMap = 0.0
    private var previousMap = 0.0
    private var previousInjection = 0.0
    private var lifting = false
    private var lowestLiftInjection = 0.0
    private var loadSince: Long? = null
    private var armed = false
    private var peakMap = 0.0
    private var lastBlow: Long? = null
    fun reset() {
        samples.clear(); lastAt = null; turboVirtualBoost = 0.0
        filteredRpm = 0.0; filteredMap = 0.0; previousMap = 0.0
        loadSince = null; armed = false; peakMap = 0.0; lastBlow = null
        previousInjection = 0.0; lifting = false; lowestLiftInjection = 0.0
    }
    fun update(rpm: Double, map: Double, injection: Double, now: Long, c: TurboConfig): Output {
        val old = lastAt
        if (!c.enabled || !rpm.isFinite() || !map.isFinite() || !injection.isFinite() ||
            rpm !in 0.0..9000.0 || map !in 0.0..1200.0 || injection !in 0.0..55.0) {
            reset(); return Output(0.0, 0.7, false)
        }
        if (old != null && (now <= old || now - old > 4000)) reset()
        val dt = ((now - (lastAt ?: now)).coerceIn(1, 4000)) / 1000.0
        lastAt = now
        samples.addLast(doubleArrayOf(rpm, map, injection))
        if (samples.size > 3) samples.removeFirst()
        if (samples.size < 3) return Output(0.0, 0.7, false)
        fun median(i: Int) = samples.map { it[i] }.sorted()[1]
        val r = median(0); val m = median(1); val inj = median(2)
        val alpha = 1.0 - exp(-dt / 0.18)
        if (filteredRpm == 0.0) { filteredRpm = r; filteredMap = m; previousMap = m }
        // Median rejects isolated RPM and MAP spikes; EMA smooths the confirmed trend.
        filteredRpm += alpha * (r - filteredRpm)
        filteredMap += alpha * (m - filteredMap)
        val sensitivity = c.sensitivity.coerceIn(0,100)
        val ratio = .45 + sensitivity * .0035
        val minimumInjectionDrop = .9 - sensitivity * .004
        fun injectionDropped(value: Double) = previousInjection >= 1.0 &&
            previousInjection - value >= minimumInjectionDrop && value <= previousInjection * ratio
        val rawInjectionDrop = injectionDropped(injection)
        // Fast path: two independent channels agree in the first valid received sample.
        // An isolated bad RPM, MAP or injection value cannot trigger this path by itself.
        val fastLift = rawInjectionDrop && previousMap - map >= 75 - sensitivity * .4 && dt <= 1.5
        // If MAP arrives later, the median confirms two low injection samples, without
        // making the valve wait for the slower MAP/boost smoothing filters.
        val injectionLift = injectionDropped(inj) && injectionDropped(injection) && map <= previousMap + 15
        val drop = previousMap - m
        val requiredDrop = 230.0 - sensitivity * 1.5
        val falling = drop / dt >= (400 - sensitivity * 2.5) && peakMap - m >= requiredDrop
        val release = fastLift || injectionLift || falling

        if (lifting) {
            lowestLiftInjection = minOf(lowestLiftInjection,injection)
            val reopened = inj >= lowestLiftInjection * 1.3 + .25 &&
                injection >= lowestLiftInjection * 1.3 + .25 && m >= c.minMap && map >= c.minMap
            if (reopened) lifting = false
        }
        val blow = c.valve && armed && !lifting && release && r >= max(1100,c.startRpm-200) &&
            (lastBlow == null || now-lastBlow!! >= c.cooldownMs)
        if (release) {
            lifting = true; lowestLiftInjection = injection
            armed = false; peakMap = 0.0; loadSince = null
            if (blow) lastBlow = now
        }
        val loaded = !lifting && filteredRpm >= c.startRpm && m >= c.minMap && inj > .2
        if (loaded) {
            if (loadSince == null) loadSince = now
            peakMap = max(peakMap,m)
            if (now-loadSince!! >= 600 && turboVirtualBoost >= 12) armed = true
        } else loadSince = null
        if (m < c.minMap-100 && !blow) { armed = false; peakMap = 0.0 }
        previousMap = m
        previousInjection = inj
        val rpmLoad = ((filteredRpm - c.startRpm + 500) / 4000.0).coerceIn(0.0, 1.0)
        val mapLoad = ((filteredMap - c.minMap + 80) / (1080.0 - c.minMap)).coerceIn(0.0, 1.0)
        val injectionLoad = (inj / 8.0).coerceIn(0.0, 1.0)
        val target = if (loaded && !blow) (100 * rpmLoad * mapLoad * (0.35 + 0.65 * injectionLoad) *
            (c.intensity.coerceIn(0,100) / 70.0)).coerceIn(0.0, 100.0) else 0.0
        val tau = (if (target > turboVirtualBoost) c.fillMs else c.decayMs).coerceAtLeast(100) / 1000.0
        turboVirtualBoost += (1 - exp(-dt / tau)) * (target - turboVirtualBoost)
        if (blow) turboVirtualBoost *= 0.45
        // Boost already combines RPM and load. Match the approved C preview's pitch range.
        val pitch = (0.72 + 0.82 * turboVirtualBoost / 100).coerceIn(0.5, 2.0)
        return Output(turboVirtualBoost, pitch, blow, lifting)
    }
}
