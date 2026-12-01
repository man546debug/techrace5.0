package br.com.anderson.techrace

import android.media.AudioManager
import kotlin.math.log10
import kotlin.math.roundToInt

/** Gain above unity is an audio effect, never an out-of-range MediaPlayer volume. */
object AlarmGain {
    fun playerVolume(percent: Int): Float = percent.coerceIn(0,100) / 100f
    fun boostMillibels(percent: Int): Int = if (percent <= 100) 0 else
        (2000 * log10(percent.coerceAtMost(200) / 100.0)).roundToInt()
}

/** Temporary stream changes. Restore only values still owned by this alert. */
class AlarmAudioPriority(private val audio: AudioManager) {
    private data class Change(val stream: Int, val original: Int, val applied: Int)
    private val changes = mutableListOf<Change>()
    private fun change(stream: Int, value: Int) {
        try {
            val old = audio.getStreamVolume(stream)
            if (old == value) return
            audio.setStreamVolume(stream,value,0)
            val applied = audio.getStreamVolume(stream)
            if (applied != old) changes.add(Change(stream,old,applied))
        } catch (_: Exception) { /* Fixed-volume/vendor/DND policy: keep normal alarm playback. */ }
    }
    fun begin(boosted: Boolean, duckMusic: Boolean) {
        end()
        if (boosted) try {
            change(AudioManager.STREAM_ALARM,audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
        } catch (_: Exception) {}
        if (duckMusic) try {
            val before = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            val music = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            change(AudioManager.STREAM_MUSIC,(music*.2).toInt())
            // Some head units alias all streams to the same hardware control.
            // Do not attenuate an alarm through an aliased MUSIC stream.
            if (audio.getStreamVolume(AudioManager.STREAM_ALARM) < before) {
                val change = changes.lastOrNull()?.takeIf { it.stream==AudioManager.STREAM_MUSIC }
                if (change!=null) { restore(change); changes.remove(change) }
            }
        } catch (_: Exception) {}
    }
    private fun restore(change: Change) {
        try {
            if (audio.getStreamVolume(change.stream)==change.applied)
                audio.setStreamVolume(change.stream,change.original,0)
        } catch (_: Exception) {}
    }
    fun end() { changes.asReversed().forEach(::restore); changes.clear() }
}
