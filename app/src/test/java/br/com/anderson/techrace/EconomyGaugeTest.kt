package br.com.anderson.techrace

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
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
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EconomyGaugeTest {
    @Test fun selectorSwipeAndRenderingStayInsideGauge() {
        for ((w, h) in listOf(800 to 480, 1024 to 600, 1280 to 720, 768 to 1024, 1080 to 2160)) {
            val view = DashboardView(RuntimeEnvironment.getApplication()).apply {
                connected = true
                updateData(TechRaceLiveData(2500.0, 3.0, 30.0, 0, 0, 100, 1.2, 850))
            }
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
            val scale = min(w / (if (w > h) 1536f else 1024f), h / (if (w > h) 1024f else 1536f))
            val b = DashboardLayout(w / scale, h / scale).gauge
            val gs = min(b.width / 560f, b.height / 453f)
            fun gaugeX(v: Float) = (b.left + (b.width - 560 * gs) / 2 + (v-12)*gs)*scale
            fun gaugeY(v: Float) = (b.top + (b.height - 453 * gs) / 2 + (v-205)*gs)*scale
            fun event(action: Int, x: Float, y: Float) {
                val e = MotionEvent.obtain(0, 0, action, x, y, 0)
                view.onTouchEvent(e); e.recycle()
            }
            val rpm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(rpm))
            event(MotionEvent.ACTION_DOWN, gaugeX(348f), gaugeY(620f))
            event(MotionEvent.ACTION_UP, gaugeX(348f), gaugeY(620f))
            assertEquals(DashboardView.GaugeMode.ECONOMY, view.gaugeMode)
            val eco = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(eco))
            // Every pixel outside the component is unchanged by the new mode.
            for (y in 0 until h) for (x in 0 until w) {
                if (x < b.left*scale-2 || x > b.right*scale+2 || y < b.top*scale-2 || y > b.bottom*scale+2)
                    assertEquals("outside gauge $w x $h at $x,$y", rpm.getPixel(x,y), eco.getPixel(x,y))
            }
            val output = File("build/dashboard-previews/economy-${w}x$h.png")
            output.parentFile?.mkdirs()
            output.outputStream().use { eco.compress(Bitmap.CompressFormat.PNG, 100, it) }
            event(MotionEvent.ACTION_DOWN, gaugeX(390f), gaugeY(490f))
            event(MotionEvent.ACTION_UP, gaugeX(190f), gaugeY(490f))
            assertEquals(DashboardView.GaugeMode.RPM, view.gaugeMode)
            assertEquals(2500.0, view.rpm, .001)
            event(MotionEvent.ACTION_DOWN, gaugeX(190f), gaugeY(490f))
            event(MotionEvent.ACTION_CANCEL, gaugeX(390f), gaugeY(490f))
            assertEquals(DashboardView.GaugeMode.RPM, view.gaugeMode)
            view.selectGauge(DashboardView.GaugeMode.ECONOMY)
            view.markCommunicationFailure()
            view.draw(Canvas(eco))
            SystemClock.sleep(4100)
            view.draw(Canvas(eco))
            rpm.recycle(); eco.recycle()
        }
    }
}
