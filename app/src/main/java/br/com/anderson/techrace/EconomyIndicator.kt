package br.com.anderson.techrace

import kotlin.math.exp

/** Relative pulse-rate demand, deliberately not a calibrated fuel economy measurement.
 * Fixed 40,000 ms.rpm reference keeps the scale comparable across samples/sessions.
 * Pulse semantics do not establish whether the displayed correction is already included;
 * do not multiply it a second time. No MAP-to-pressure conversion or speed is invented.
 * Thresholds are initial display calibration for vehicle testing, not engine efficiency limits.
 */
class EconomyIndicator {
    data class Reading(val demand: Double?, val label: String)
    private var filtered: Double? = null
    private var lastAt: Long? = null

    fun reset() { filtered = null; lastAt = null }

    fun update(rpm: Double, injectionMs: Double, nowMs: Long): Reading {
        if (!rpm.isFinite() || !injectionMs.isFinite() || rpm !in 0.0..16000.0 || injectionMs !in 0.0..60.0) {
            reset()
            return Reading(null, "SEM LEITURA")
        }
        if (rpm < 100.0) {
            reset()
            return Reading(null, "MOTOR PARADO")
        }
        val target = ((rpm * injectionMs) / 40000.0).coerceIn(0.0, 1.0)
        val before = filtered
        val previousAt = lastAt
        val gap = if (previousAt == null) Long.MAX_VALUE else nowMs - previousAt
        val value = if (before == null || gap < 0 || gap >= 4000L) target else
            before + (1.0 - exp(-gap.toDouble() / 450.0)) * (target - before)
        filtered = value
        lastAt = nowMs
        return Reading(value, when {
            value < .45 -> "BAIXA DEMANDA"
            value < .80 -> "DEMANDA MÉDIA"
            else -> "ALTA DEMANDA"
        })
    }
}
