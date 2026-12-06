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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class MapCalibrationTest {
    private fun p(v:Double,m:Double)=MapCalibration.Point(v,m)
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    @Test fun arbitraryTwoPointCalibrationInterpolatesAndExtrapolates() {
        val c=MapCalibration(listOf(p(.5,200.0),p(2.0,950.0)))
        assertTrue(c.valid()); assertEquals(575.0,c.pressure(1.25),.00001)
        assertEquals(0.0,c.pressure(0.0),0.0); assertEquals(1200.0,c.pressure(2.5),0.0)
    }
    @Test fun threePointsFitBothSlopesAndRemainContinuous() {
        val c=MapCalibration(listOf(p(.3,100.0),p(1.3,600.0),p(2.49,970.0)))
        assertTrue(c.valid()); assertEquals(350.0,c.pressure(.8),.00001)
        assertEquals(785.0,c.pressure(1.895),.00001)
        for(pt in c.points) assertEquals(pt.mbar,c.pressure(pt.volts),.00001)
        assertEquals(600.0,c.pressure(1.3-1e-9),.00001)
        assertEquals(600.0,c.pressure(1.3+1e-9),.00001)
    }
    @Test fun invalidSamplesDoNotOverwritePreviousCalibration() {
        val store=MapCalibrationStore(RuntimeEnvironment.getApplication())
        assertTrue(store.save(listOf(p(.4,200.0),p(2.4,1000.0))))
        for(points in listOf(listOf(p(.4,200.0)), listOf(p(.4,200.0),p(.4,1000.0)),
            listOf(p(.4,1000.0),p(2.4,200.0)), listOf(p(Double.NaN,200.0),p(2.4,1000.0)),
            listOf(p(.4,-1.0),p(2.4,1000.0)), listOf(p(.4,200.0),p(5.0,1000.0)),
            listOf(p(.4,200.0),p(.45,1000.0)))) {
            assertFalse(store.save(points)); assertEquals(600.0,store.scale().pressure(1.4),.00001)
        }
    }
    @Test fun persistsAndUsesSameScaleForDashboardAndTurboWithoutChangingRawData() {
        val ctx=RuntimeEnvironment.getApplication()
        assertTrue(MapCalibrationStore(ctx).save(listOf(p(2.49,970.0),p(.4,200.0),p(1.2,550.0))))
        val restored=MapCalibrationStore(ctx).measured()!!
        assertEquals(970.0,MapDisplay(ctx).pressure(2.49),.00001)
        assertEquals(MapDisplay(ctx).pressure(.8),TurboConfig(mapCalibration=restored).mapEstimate(.8),0.0)
        assertEquals(3,restored.points.size)
        ctx.getSharedPreferences("techrace_turbo",0).edit().clear().commit()
        assertEquals(970.0,MapCalibrationStore(ctx).scale().pressure(2.49),.00001)
    }
    @Test fun legacyScaleIsPreservedAndBadSavedDataFallsBack() {
        val ctx=RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("techrace_turbo",0).edit().putFloat("mapZeroVolts",.2f).putFloat("map1000Volts",2.49f).commit()
        ctx.getSharedPreferences("techrace_map_calibration",0).edit().putString("points","broken").commit()
        assertNull(MapCalibrationStore(ctx).measured())
        assertEquals(500.0,MapCalibrationStore(ctx).scale().pressure(1.345),.001)
    }
    @Test fun dialogRejectsPartialPointsAcceptsCommaAndPersistsAfterReopen() {
        val ctrl=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            var saved=0
            MapCalibrationDialog(ctrl.get()) { saved++ }.show()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog=ShadowAlertDialog.getLatestAlertDialog()
            val fields=views(dialog.window!!.decorView).filterIsInstance<EditText>()
            assertTrue(fields.all { it.text.isNotEmpty() })
            assertEquals("300.0",fields[1].text.toString())
            assertEquals("950.0",fields[3].text.toString())
            val labels=views(dialog.window!!.decorView).filterIsInstance<TextView>().joinToString(" ") { it.text }
            assertTrue(labels.contains("scanner OBD")); assertFalse(labels.contains("AlfaOBD"))
            assertNull(MapCalibrationStore(ctrl.get()).measured())
            val third=views(dialog.window!!.decorView).filterIsInstance<CheckBox>().single()
            assertFalse(third.isChecked); assertFalse(fields[4].isEnabled)
            third.isChecked=true
            fields[5].setText("")
            fields[0].setText("0,4");fields[1].setText("200")
            fields[2].setText("2,49");fields[3].setText("970");fields[4].setText("1,2")
            assertEquals("0,4",fields[0].text.toString())
            assertEquals("2,49",fields[2].text.toString())
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertTrue(dialog.isShowing);assertEquals(0,saved)
            third.isChecked=false
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertFalse(dialog.isShowing);assertEquals(1,saved)
            MapCalibrationDialog(ctrl.get()) {}.show()
            shadowOf(Looper.getMainLooper()).idle()
            val reopened=ShadowAlertDialog.getLatestAlertDialog()
            val inputs=views(reopened.window!!.decorView).filterIsInstance<EditText>()
            assertFalse(inputs[4].isEnabled)
            assertEquals("0.4",inputs[0].text.toString());assertEquals("970.0",inputs[3].text.toString())
            inputs[0].setText("1.0");reopened.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            assertEquals(.4,MapCalibrationStore(ctrl.get()).measured()!!.points[0].volts,0.0)
        } finally { ctrl.pause().stop().destroy() }
    }
    @Test fun calibrationIsAccessibleFromSettings() {
        val ctrl=Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a=ctrl.get()
            MainActivity::class.java.getDeclaredMethod("showConfig").apply { isAccessible=true }.invoke(a)
            val dialog=ShadowAlertDialog.getLatestAlertDialog();val adapter=dialog.listView.adapter
            val index=(0 until adapter.count).single { adapter.getItem(it).toString()=="Calibração do MAP" }
            dialog.listView.performItemClick(null,index,index.toLong())
            assertEquals(6,views(ShadowAlertDialog.getLatestAlertDialog().window!!.decorView).filterIsInstance<EditText>().size)
        } finally { ctrl.pause().stop().destroy() }
    }
}
