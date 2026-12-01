package br.com.anderson.techrace

import android.content.Context

/** Presentation only: never modifies telemetry, history or the ECU. */
class MapDisplay(context: Context) {
    private val display = context.getSharedPreferences("techrace_settings", Context.MODE_PRIVATE)
    private val calibration = context.getSharedPreferences("techrace_turbo", Context.MODE_PRIVATE)
    val inMbar: Boolean get() = display.getBoolean("map_display_mbar", false)
    fun toggle(): Boolean = display.edit().putBoolean("map_display_mbar", !inMbar).commit()
    fun pressure(volts: Double): Double {
        val zero = calibration.getFloat("mapZeroVolts", 0f).toDouble()
        val full = calibration.getFloat("map1000Volts", 2.5f).toDouble()
        val valid = zero.isFinite() && full.isFinite() && zero in 0.0..2.4 &&
            full in 0.1..2.5 && full - zero >= .099999
        val scale = if (valid) TurboConfig(mapZeroVolts=zero, map1000Volts=full) else TurboConfig()
        return scale.mapEstimate(volts)
    }
}
