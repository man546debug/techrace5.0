package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.CheckBox
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowMediaPlayer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TemperatureRepeatPlaybackTest {
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun player(a:TelemetryAlarms)=TelemetryAlarms::class.java.getDeclaredField("player").apply { isAccessible=true }.get(a) as MediaPlayer?
    @Test fun shortTemperatureAudioLoopsForTenSecondsAndRepeatsOnlyWithFreshHighReadings() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup(); val activity=controller.get()
        val alarms=TelemetryAlarms(activity)
        try {
            ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(800,0) }
            activity.getSharedPreferences("techrace_alarms",0).edit().putBoolean("temperature_enabled",true).putInt("temperature_limit",100).commit()
            val audio=activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,10,0)
            alarms.start(); alarms.update(110,2000.0)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(player(alarms)!!.isLooping)
            for(time in 250..9750 step 250) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)); alarms.update(110,2000.0)
                assertNotNull(player(alarms))
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)); alarms.update(110,2000.0)
            assertNull(player(alarms)); assertEquals(10,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            for(time in 10250..59750 step 250) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)); alarms.update(110,2000.0)
                assertNull(player(alarms))
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)); alarms.update(110,2000.0)
            assertNotNull(player(alarms))
            alarms.update(100,2000.0); assertNull(player(alarms))
            assertEquals(10,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            alarms.update(110,2000.0)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61)) // no fresh data: no recurring playback
            assertNull(player(alarms))
        } finally { alarms.close(); controller.pause().stop().destroy() }
    }
    @Test fun normalTemperatureVolumePersistsAndRpmRemainsIndependent() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup(); val activity=controller.get()
        val alarms=TelemetryAlarms(activity)
        try {
            alarms.start(); alarms.showSettings(); shadowOf(Looper.getMainLooper()).idle()
            val d=ShadowAlertDialog.getLatestAlertDialog(); val widgets=views(d.window!!.decorView)
            val sliders=widgets.filterIsInstance<SeekBar>()
            val temp=sliders.single { it.contentDescription.toString().contains("Temperatura") }
            val rpm=sliders.single { it.contentDescription.toString().contains("RPM") }
            assertEquals(100,temp.max); assertEquals(100,rpm.max)
            temp.progress=85; rpm.progress=35
            widgets.filterIsInstance<CheckBox>().single { it.text.startsWith("Reduzir música") }.isChecked=false
            d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            val next=TelemetryAlarms(activity)
            assertEquals(85,next.volume(TelemetryAlarms.Kind.TEMPERATURE)); assertEquals(35,next.volume(TelemetryAlarms.Kind.RPM))
            assertFalse(activity.getSharedPreferences("techrace_alarms",0).getBoolean("temperature_duck_music",true))
            next.close()
        } finally { alarms.close(); controller.pause().stop().destroy() }
    }
    @Test fun muteDoesNotDuckMusicAndStopOrBackgroundRestoresOwnedVolumes() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup(); val activity=controller.get()
        val alarms=TelemetryAlarms(activity)
        try {
            ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(800,0) }
            val prefs=activity.getSharedPreferences("techrace_alarms",0)
            prefs.edit().putBoolean("temperature_enabled",true).putInt("temperature_volume",0).commit()
            val audio=activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,10,0)
            alarms.start(); alarms.update(110,2000.0)
            assertNull(player(alarms)); assertEquals(10,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            alarms.reset(); prefs.edit().putInt("temperature_volume",100).commit()
            alarms.update(110,2000.0); shadowOf(Looper.getMainLooper()).idle()
            assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            alarms.stop(); assertNull(player(alarms)); assertEquals(10,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally { alarms.close(); controller.pause().stop().destroy() }
    }
    @Test fun legacyBoostIsMigratedToNormalVolumeAndPlaybackNeverRaisesAlarmStream() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup(); val activity=controller.get()
        val prefs=activity.getSharedPreferences("techrace_alarms",0)
        prefs.edit().putInt("temperature_volume",200).putString("temperature_name","Meu aviso")
            .putInt("rpm_volume",35).putBoolean("temperature_enabled",true).commit()
        val alarms=TelemetryAlarms(activity)
        try {
            ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(800,0) }
            assertEquals(100,prefs.getInt("temperature_volume",0))
            assertEquals("Meu aviso",alarms.soundName(TelemetryAlarms.Kind.TEMPERATURE))
            assertEquals(35,alarms.volume(TelemetryAlarms.Kind.RPM))
            val audio=activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.setStreamVolume(AudioManager.STREAM_ALARM,2,0)
            alarms.start(); alarms.update(110,2000.0); shadowOf(Looper.getMainLooper()).idle()
            assertNotNull(player(alarms)); assertTrue(player(alarms)!!.isPlaying)
            assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_ALARM))
            alarms.stopSound(); assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_ALARM))
        } finally { alarms.close(); controller.pause().stop().destroy() }
    }
    @Test fun temperaturePreviewSurvivesColdDisabledAndStaleTelemetryForItsFullWindow() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup(); val activity=controller.get()
        val alarms=TelemetryAlarms(activity)
        try {
            ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(800,0) }
            alarms.start(); alarms.showSettings(); shadowOf(Looper.getMainLooper()).idle()
            val d=ShadowAlertDialog.getLatestAlertDialog()
            views(d.window!!.decorView).filterIsInstance<android.widget.Button>()
                .single { it.text.toString()=="Testar som de Temperatura" }.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertNotNull(player(alarms))
            alarms.update(30,1000.0); assertNotNull(player(alarms))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
            assertNotNull(player(alarms)); assertTrue(player(alarms)!!.isPlaying)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
            assertNull(player(alarms))
            d.dismiss()
        } finally { alarms.close(); controller.pause().stop().destroy() }
    }

}
