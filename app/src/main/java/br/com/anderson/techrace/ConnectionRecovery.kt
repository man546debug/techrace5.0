package br.com.anderson.techrace

data class ConnectionTarget(val type: String, val vendorId: Int = -1, val productId: Int = -1,
    val address: String = "")

/** Recovery only opens a remembered transport. It never contains or replays an ECU write. */
class ConnectionRecovery {
    var target: ConnectionTarget? = null
        private set
    var recovering = false
        private set
    var inFlight = false
        private set
    var attempts = 0
        private set
    private var allowed = false

    fun restore(target: ConnectionTarget) {
        this.target = target
        allowed = true
        recovering = true
        inFlight = false
    }
    fun connected(target: ConnectionTarget) {
        this.target = target
        allowed = true
        recovering = false
        inFlight = false
        // Reset the backoff only after valid ECU data, not merely after opening an adapter.
    }
    fun healthy() { attempts = 0 }
    fun lost() {
        inFlight = false
        recovering = allowed && target != null
    }
    fun beginAttempt(): Boolean {
        if (!recovering || inFlight || !allowed || target == null) return false
        inFlight = true
        attempts++
        return true
    }
    fun failed() { inFlight = false }
    fun pauseForSelection() { recovering = false; inFlight = false }
    fun stop() {
        allowed = false
        recovering = false
        inFlight = false
        attempts = 0
    }
    fun delayMs(): Long = when (attempts) { 0 -> 1000L; 1 -> 2000L; 2 -> 5000L; 3 -> 10000L; else -> 30000L }
}
