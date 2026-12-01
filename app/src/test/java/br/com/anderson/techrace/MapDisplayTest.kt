package br.com.anderson.techrace

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapDisplayTest {
    @Test fun tappingMapTogglesAndPersistsWithoutChangingPixelsOutsideTheMapCard() {
        val context=RuntimeEnvironment.getApplication()
        for ((w,h) in listOf(800 to 480,1024 to 600,1280 to 720,768 to 1024)) {
            context.getSharedPreferences("techrace_settings",0).edit().remove("map_display_mbar").commit()
            val view=DashboardView(context)
            view.updateData(TechRaceLiveData(2500.0,4.2,20.0,0,0,100,2.49,800))
            view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)
            val scale=min(w/(if(w>h)1536f else 1024f),h/(if(w>h)1024f else 1536f))
            val bounds=DashboardLayout(w/scale,h/scale).map
            val x=(bounds.left+bounds.right)/2*scale; val y=(bounds.top+bounds.bottom)/2*scale
            fun event(action:Int,xx:Float=x,yy:Float=y) {
                val e=MotionEvent.obtain(0,0,action,xx,yy,0); view.onTouchEvent(e); e.recycle()
            }
            val before=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); view.draw(Canvas(before))
            assertFalse(view.mapInMbar)
            event(MotionEvent.ACTION_DOWN); event(MotionEvent.ACTION_UP)
            assertTrue(view.mapInMbar); assertEquals(996.0,view.displayedMap,.01)
            assertEquals(2.49,view.mapVoltage,0.0); assertEquals(2500.0,view.rpm,0.0)
            assertEquals(DashboardView.GaugeMode.RPM,view.gaugeMode)
            assertTrue(DashboardView(context).mapInMbar)
            val after=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); view.draw(Canvas(after))
            for(yy in 0 until h) for(xx in 0 until w) {
                if(xx<bounds.left*scale-2 || xx>bounds.right*scale+2 || yy<bounds.top*scale-2 || yy>bounds.bottom*scale+2)
                    assertEquals("Outside MAP at $w x $h ($xx,$yy)",before.getPixel(xx,yy),after.getPixel(xx,yy))
            }
            val file=File("build/dashboard-previews/map-mbar-${w}x$h.png"); file.parentFile?.mkdirs()
            file.outputStream().use { after.compress(Bitmap.CompressFormat.PNG,100,it) }
            event(MotionEvent.ACTION_DOWN); event(MotionEvent.ACTION_CANCEL); event(MotionEvent.ACTION_UP)
            assertTrue(view.mapInMbar)
            event(MotionEvent.ACTION_DOWN); event(MotionEvent.ACTION_UP,x+60,y)
            assertTrue(view.mapInMbar) // drag is not a tap
            event(MotionEvent.ACTION_DOWN); event(MotionEvent.ACTION_UP)
            assertFalse(view.mapInMbar); assertEquals(2.49,view.displayedMap,0.0)
            before.recycle(); after.recycle()
        }
    }
    @Test fun usesAdjustableCalibrationAndRefreshesItWithoutAlteringRawVoltage() {
        val context=RuntimeEnvironment.getApplication()
        val display=MapDisplay(context)
        assertEquals(500.0,display.pressure(1.25),.001)
        context.getSharedPreferences("techrace_turbo",0).edit().putFloat("mapZeroVolts",.2f).putFloat("map1000Volts",2.49f).commit()
        assertEquals(1000.0,display.pressure(2.49),.001)
        assertEquals(500.0,display.pressure(1.345),.001)
    }
    @Test fun malformedCalibrationFallsBackToEstimateWithoutDivisionByZero() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("techrace_turbo",0).edit().putFloat("mapZeroVolts",1f).putFloat("map1000Volts",1f).commit()
        assertEquals(500.0,MapDisplay(context).pressure(1.25),.001)
    }
}
