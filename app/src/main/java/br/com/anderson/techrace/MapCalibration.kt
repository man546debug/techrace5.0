package br.com.anderson.techrace

import android.content.Context
import org.json.JSONArray

/** Absolute pressure from paired TechRace voltage / reference pressure measurements. */
data class MapCalibration(val points: List<Point>) {
    data class Point(val volts: Double, val mbar: Double)
    fun valid(): Boolean = points.size in 2..3 && points.all {
        it.volts.isFinite() && it.mbar.isFinite() && it.volts in 0.0..2.5 && it.mbar in 0.0..1200.0
    } && points.zipWithNext().all { (a,b) -> b.volts-a.volts >= .019999 && b.mbar-a.mbar >= 1.0 } &&
        points.last().volts-points.first().volts >= .099999

    /** Linear interpolation; outside measured range use nearest segment, bounded to 0..1200 mbar. */
    fun pressure(volts: Double): Double {
        if (!volts.isFinite() || !valid()) return 0.0
        val index = points.zipWithNext().indexOfFirst { (_,b) -> volts <= b.volts }
            .let { if (it < 0) points.size-2 else it }
        val a=points[index]; val b=points[index+1]
        return (a.mbar+(volts-a.volts)*(b.mbar-a.mbar)/(b.volts-a.volts)).coerceIn(0.0,1200.0)
    }
}

class MapCalibrationStore(context: Context) {
    private val prefs=context.getSharedPreferences("techrace_map_calibration",0)
    private val legacy=context.getSharedPreferences("techrace_turbo",0)
    fun measured(): MapCalibration? = try {
        val rows=JSONArray(prefs.getString("points",null) ?: "[]")
        MapCalibration((0 until rows.length()).map { i ->
            val row=rows.getJSONArray(i); require(row.length()==2)
            MapCalibration.Point(row.getDouble(0),row.getDouble(1))
        }).takeIf { it.valid() }
    } catch (_: Exception) { null }
    fun scale(): MapCalibration = measured() ?: run {
        val z=legacy.getFloat("mapZeroVolts",0f).toDouble()
        val f=legacy.getFloat("map1000Volts",2.5f).toDouble()
        val usable=z.isFinite() && f.isFinite() && z in 0.0..2.4 && f in .1..2.5 && f-z>=.099999
        MapCalibration(listOf(MapCalibration.Point(if(usable) z else 0.0,0.0),
            MapCalibration.Point(if(usable) f else 2.5,1000.0)))
    }
    fun save(points: List<MapCalibration.Point>): Boolean {
        val scale=MapCalibration(points.sortedBy { it.volts })
        if(!scale.valid()) return false
        val rows=JSONArray()
        scale.points.forEach { rows.put(JSONArray().put(it.volts).put(it.mbar)) }
        return prefs.edit().putString("points",rows.toString()).commit()
    }
    fun reset()=prefs.edit().remove("points").commit()
}
