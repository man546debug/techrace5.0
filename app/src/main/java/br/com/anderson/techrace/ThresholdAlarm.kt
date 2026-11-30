package br.com.anderson.techrace

/** One alert per excursion; hysteresis prevents noise near the threshold from retriggering. */
class ThresholdAlarm(private val hysteresis: Double) {
    private var active = false
    fun reset() { active = false }
    fun update(value: Double?, enabled: Boolean, limit: Double): Boolean {
        if (!enabled || value == null || !value.isFinite() || !limit.isFinite()) {
            reset()
            return false
        }
        if (active) {
            if (value <= limit - hysteresis) active = false
            return false
        }
        if (value > limit) {
            active = true
            return true
        }
        return false
    }
}
