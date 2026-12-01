package br.com.anderson.techrace

import android.app.AlertDialog
import android.os.Looper
import android.view.*
import android.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowMediaPlayer

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TurboIntegrationTest {
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun turbo(a:MainActivity)=MainActivity::class.java.getDeclaredField("turboVirtual").apply { isAccessible=true }.get(a) as TurboVirtual
    private fun open(a:MainActivity):AlertDialog {
        MainActivity::class.java.getDeclaredMethod("showConfig").apply { isAccessible=true }.invoke(a)
        val d=ShadowAlertDialog.getLatestAlertDialog(); val adapter=d.listView.adapter
        val index=(0 until adapter.count).single { adapter.getItem(it).toString()=="Turbo Virtual" }
        d.listView.performItemClick(null,index,index.toLong()); shadowOf(Looper.getMainLooper()).idle()
        return ShadowAlertDialog.getLatestAlertDialog()
    }
    @Test fun settingsAreSeparateAndSurviveActivityRestartWithOriginalUiPreserved() {
        val first=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a=first.get()
            a.getSharedPreferences("techrace_alarms",0).edit().putString("temperature_name","Meu alarme").putInt("rpm_volume",31).commit()
            val dialog=open(a); val all=views(dialog.window!!.decorView)
            assertFalse(all.filterIsInstance<CheckBox>().single { it.text=="Ativar Turbo Virtual" }.isChecked)
            assertEquals(9,all.filterIsInstance<SeekBar>().size)
            all.filterIsInstance<SeekBar>().single { it.contentDescription=="Volume do assobio" }.progress=24
            all.filterIsInstance<SeekBar>().single { it.contentDescription=="Volume do espirro" }.progress=71
            all.filterIsInstance<SeekBar>().single { it.contentDescription=="Rotação inicial" }.progress=1200
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertFalse(dialog.isShowing)
            assertEquals("Meu alarme",a.getSharedPreferences("techrace_alarms",0).getString("temperature_name",null))
            assertEquals(31,a.getSharedPreferences("techrace_alarms",0).getInt("rpm_volume",0))
        } finally { first.pause().stop().destroy() }
        val second=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val c=turbo(second.get()).readConfig()
            assertFalse(c.enabled); assertEquals(24,c.whistleVolume); assertEquals(71,c.valveVolume); assertEquals(2200,c.startRpm)
        } finally { second.pause().stop().destroy() }
    }
    @Test fun invalidMapCalibrationDoesNotPersist() {
        val c=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val dialog=open(c.get()); val inputs=views(dialog.window!!.decorView).filterIsInstance<EditText>()
            inputs[0].setText("2.3"); inputs[1].setText("1.0")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertTrue(dialog.isShowing); assertEquals(0.0,turbo(c.get()).readConfig().mapZeroVolts,0.0)
        } finally { c.pause().stop().destroy() }
    }
    @Test fun bundledAlarmSoundsDifferAndExistingUserChoiceIsPreserved() {
        val c=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val alarms=TelemetryAlarms(c.get())
            assertNotEquals(alarms.defaultSound(TelemetryAlarms.Kind.RPM),alarms.defaultSound(TelemetryAlarms.Kind.TEMPERATURE))
            for(kind in TelemetryAlarms.Kind.values()) {
                c.get().contentResolver.openInputStream(alarms.defaultSound(kind))!!.use { assertTrue(it.readBytes().size>1000) }
            }
            val stored=c.get().getSharedPreferences("techrace_alarms",0)
            stored.edit().putString("rpm_name","Meu RPM").putString("rpm_file","/custom/audio").commit()
            assertEquals("Meu RPM",alarms.soundName(TelemetryAlarms.Kind.RPM))
            alarms.close(); assertEquals("/custom/audio",stored.getString("rpm_file",null))
        } finally { c.pause().stop().destroy() }
    }
    @Test fun alarmPriorityIsRaisedBeforePreparingAndReleasedOnStop() {
        val c=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(1000,0) }
            val alarms=TelemetryAlarms(c.get()); val signals=mutableListOf<Boolean>()
            alarms.onPlaybackActive={signals.add(it)}
            c.get().getSharedPreferences("techrace_alarms",0).edit().putBoolean("temperature_enabled",true).putInt("temperature_limit",100).commit()
            alarms.start(); alarms.update(110,2000.0)
            assertTrue(signals.first()); alarms.stopSound(); assertFalse(signals.last()); alarms.close()
        } finally { c.pause().stop().destroy() }
    }
}
