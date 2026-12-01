package br.com.anderson.techrace

import android.app.AlertDialog
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TelemetryAlarmsTest {
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup)
        (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun open(a: MainActivity): AlertDialog {
        MainActivity::class.java.getDeclaredMethod("showConfig").apply { isAccessible = true }.invoke(a)
        val config = ShadowAlertDialog.getLatestAlertDialog()
        val adapter = config.listView.adapter
        val index = (0 until adapter.count).single { adapter.getItem(it).toString() == "Alarmes de temperatura e RPM" }
        config.listView.performItemClick(null, index, index.toLong())
        shadowOf(Looper.getMainLooper()).idle() // deliver Dialog.onShow before pressing Save
        return ShadowAlertDialog.getLatestAlertDialog()
    }
    @Test fun bothLimitsAndIndependentActivationSurviveActivityRestart() {
        val first = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val dialog = open(first.get())
            val widgets = views(dialog.window!!.decorView)
            assertTrue(widgets.filterIsInstance<CheckBox>().filter { it.text.startsWith("Ativar alarme") }.none { it.isChecked })
            widgets.filterIsInstance<CheckBox>().single { it.text.contains("Temperatura") }.isChecked = true
            val inputs = widgets.filterIsInstance<EditText>()
            inputs.single { it.contentDescription.toString().contains("Temperatura") }.setText("103")
            inputs.single { it.contentDescription.toString().contains("RPM") }.setText("5200")
            val volumes = widgets.filterIsInstance<SeekBar>()
            assertEquals(2, volumes.size)
            volumes.single { it.contentDescription.toString().contains("Temperatura") }.progress = 35
            volumes.single { it.contentDescription.toString().contains("RPM") }.progress = 70
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertFalse(dialog.isShowing)
        } finally { first.pause().stop().destroy() }
        val next = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val widgets = views(open(next.get()).window!!.decorView)
            assertTrue(widgets.filterIsInstance<CheckBox>().single { it.text.contains("Temperatura") }.isChecked)
            assertFalse(widgets.filterIsInstance<CheckBox>().single { it.text.contains("RPM") }.isChecked)
            assertEquals("103", widgets.filterIsInstance<EditText>().single { it.contentDescription.toString().contains("Temperatura") }.text.toString())
            assertEquals("5200", widgets.filterIsInstance<EditText>().single { it.contentDescription.toString().contains("RPM") }.text.toString())
            assertEquals(35, widgets.filterIsInstance<SeekBar>().single { it.contentDescription.toString().contains("Temperatura") }.progress)
            assertEquals(70, widgets.filterIsInstance<SeekBar>().single { it.contentDescription.toString().contains("RPM") }.progress)
        } finally { next.pause().stop().destroy() }
    }
    @Test fun invalidLimitsStayInEditorAndDoNotSave() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val dialog = open(c.get())
            val input = views(dialog.window!!.decorView).filterIsInstance<EditText>()
                .single { it.contentDescription.toString().contains("RPM") }
            input.setText("0")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertTrue(dialog.isShowing); assertNotNull(input.error)
            assertFalse(c.get().getSharedPreferences("techrace_alarms", 0).contains("rpm_limit"))
        } finally { c.pause().stop().destroy() }
    }
    @Test fun audioPickerUsesSeparateRequestCodesAndCancelPreservesSettings() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            for ((label, request) in listOf("Temperatura" to TelemetryAlarms.PICK_TEMPERATURE, "RPM" to TelemetryAlarms.PICK_RPM)) {
                val dialog = open(c.get())
                views(dialog.window!!.decorView).filterIsInstance<Button>().single { it.text.toString() == "Escolher som de $label" }.performClick()
                val started = shadowOf(c.get()).nextStartedActivityForResult
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, started.intent.action)
                assertEquals("audio/*", started.intent.type)
                assertEquals(request, started.requestCode)
                shadowOf(c.get()).receiveResult(started.intent, android.app.Activity.RESULT_CANCELED, null)
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals("Alarme padrão do Android", c.get().getSharedPreferences("techrace_alarms", 0).getString(if (label == "RPM") "rpm_name" else "temperature_name", "Alarme padrão do Android"))
                ShadowAlertDialog.getLatestAlertDialog().dismiss()
            }
        } finally { c.pause().stop().destroy() }
    }
    @Test fun muteAndFullVolumeAreIndependentAndDefaultsPreserveOldLoudness() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val dialog = open(c.get())
            val sliders = views(dialog.window!!.decorView).filterIsInstance<SeekBar>()
            assertTrue(sliders.all { it.progress == 100 })
            sliders.single { it.contentDescription.toString().contains("Temperatura") }.progress = 0
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            val stored = c.get().getSharedPreferences("techrace_alarms", 0)
            assertEquals(0, stored.getInt("temperature_volume", -1))
            assertEquals(100, stored.getInt("rpm_volume", -1))
        } finally { c.pause().stop().destroy() }
    }

}
