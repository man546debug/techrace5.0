package br.com.anderson.techrace

/** Optional repeat interval and hold use monotonic timestamps from real samples. */
class ThresholdAlarm(
    private val hysteresis: Double,
    private val holdMs: Long = 0L,
    private val maxSampleGapMs: Long = 4000L,
    private val repeatMs: Long = 0L
) {
    private var active = false
    private var lastTriggeredAt: Long? = null
    private var aboveSince: Long? = null
    private var lastSampleAt: Long? = null
    fun invalidatePending() { aboveSince = null; lastSampleAt = null }
    fun reset() { active = false; lastTriggeredAt = null; invalidatePending() }

    fun update(value: Double?, enabled: Boolean, limit: Double, nowMs: Long = 0L): Boolean {
        if (!enabled || value == null || !value.isFinite() || !limit.isFinite()) {
            reset()
            return false
        }
        val previousAt = lastSampleAt
        if (previousAt != null && (nowMs < previousAt || nowMs - previousAt >= maxSampleGapMs))
            aboveSince = null
        lastSampleAt = nowMs
        if (active) {
            if (value <= limit - hysteresis) { active = false; lastTriggeredAt = null }
            val last = lastTriggeredAt
            if (last != null && nowMs < last) lastTriggeredAt = nowMs
            if (active && value > limit && repeatMs > 0 && last != null && nowMs >= last && nowMs - last >= repeatMs) {
                lastTriggeredAt = nowMs
                return true
            }
            return false
        }
        if (value <= limit) {
            aboveSince = null
            return false
        }
        if (holdMs > 0) {
            val since = aboveSince
            if (since == null) { aboveSince = nowMs; return false }
            // Strictly more than one second for RPM; a single high sample never triggers.
            if (nowMs - since <= holdMs) return false
        }
        active = true
        lastTriggeredAt = nowMs
        aboveSince = null
        return true
    }
}
