package br.com.anderson.techrace

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView

/** Display the supplied brand artwork before opening the existing dashboard. */
class SplashActivity : Activity() {
    private var backgroundOnly=false
    private val handler = Handler(Looper.getMainLooper())
    private val openDashboard = Runnable {
        if (!backgroundOnly && !isFinishing && !isDestroyed) {
            startActivity(Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (intent?.action == android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) {
                    action = intent.action
                    intent.extras?.let { putExtras(it) }
                }
            })
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(StartupSettings(this).minimized && MonitoringControl.notificationsAvailable(this) && intent?.action!=android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED &&
            intent?.action!=MonitoringControl.SHOW_PANEL && MonitoringControl.start(this)) {
            backgroundOnly=true;finish();return
        }
        val padding = (24 * resources.displayMetrics.density).toInt()
        setSafeContentView(ImageView(this).apply {
            setBackgroundColor(Color.WHITE)
            setImageResource(R.drawable.techrace_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(padding, padding, padding, padding)
            contentDescription = "TechRace Fuel Injection"
        }, Color.WHITE)
    }

    override fun onResume() {
        super.onResume()
        if(!backgroundOnly) handler.postDelayed(openDashboard, 1400L)
    }

    override fun onPause() {
        handler.removeCallbacks(openDashboard)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
