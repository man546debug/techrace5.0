package br.com.anderson.techrace

import android.content.Context

/** Presentation only: never modifies telemetry, history or the ECU. */
class MapDisplay(context: Context) {
    private val display = context.getSharedPreferences("techrace_settings", Context.MODE_PRIVATE)
    private val calibration = MapCalibrationStore(context)
    val inMbar: Boolean get() = display.getBoolean("map_display_mbar", false)
    fun toggle(): Boolean = display.edit().putBoolean("map_display_mbar", !inMbar).commit()
    fun pressure(volts: Double): Double = calibration.scale().pressure(volts)
}
