package br.com.anderson.techrace

import android.app.Service
import android.app.NotificationManager
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbDevice
import android.content.pm.ServiceInfo
import android.os.*

/** User-visible connected-device foreground service; no activity or ECU writes needed. */
class MonitoringService : Service() {
    companion object { const val STOP="br.com.anderson.techrace.STOP_MONITORING" }
    private val session get()=MonitoringControl.session(this)
    private var explicitStop=false
    private var activated=false
    private val handler=Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock?=null
    private var lastNotification=0L
    private var lastWakeRenewal=0L
    private val wakeTick=object:Runnable {
        override fun run() { maintainWake();handler.postDelayed(this,4*60*1000L) }
    }
    private val usbEvents=object: BroadcastReceiver() {
        override fun onReceive(context: Context?,intent: Intent?) {
            val device=if(Build.VERSION.SDK_INT>=33) intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE,UsbDevice::class.java)
                else { @Suppress("DEPRECATION") intent?.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) }
            session.usbChanged(if(intent?.action==UsbManager.ACTION_USB_DEVICE_DETACHED) device?.deviceId else null)
        }
    }
    override fun onCreate() {
        super.onCreate()
        val filter=IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED).apply { addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        if(Build.VERSION.SDK_INT>=33) registerReceiver(usbEvents,filter,Context.RECEIVER_NOT_EXPORTED)
        else { @Suppress("DEPRECATION") registerReceiver(usbEvents,filter) }
    }
    override fun onBind(intent:Intent?): IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val prefs=getSharedPreferences("techrace_settings",0)
        if(intent?.action==STOP) {
            explicitStop=true
            prefs.edit().putBoolean("monitor_service_wanted",false).putBoolean("connection_wanted",false).commit()
            stopSelf();return START_NOT_STICKY
        }
        if(!prefs.getBoolean("monitor_service_wanted",false) || !MonitoringControl.canRun(this)) {
            stopSelf();return START_NOT_STICKY
        }
        try {
            val note=MonitoringControl.notification(this,session.status)
            if(Build.VERSION.SDK_INT>=29) startForeground(MonitoringControl.NOTIFICATION,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(MonitoringControl.NOTIFICATION,note)
        } catch (_: Exception) {
            MonitoringControl.unavailable(this,"Abra o painel para liberar o monitoramento no Android")
            stopSelf();return START_NOT_STICKY
        }
        if(!activated) {
            activated=true
            wake=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"TechRace:monitor").apply { setReferenceCounted(false) }
            session.onStatus={ text ->
                maintainWake()
                if(SystemClock.elapsedRealtime()-lastNotification>=1500) {
                    lastNotification=SystemClock.elapsedRealtime()
                    (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                        .notify(MonitoringControl.NOTIFICATION,MonitoringControl.notification(this,text))
                }
            }
            session.serviceStarted();handler.post(wakeTick)
        }
        return START_STICKY
    }
    private fun maintainWake() {
        val reading=getSharedPreferences("techrace_settings",0).getBoolean("resume_reading",true)
        if(activated && session.transport!=null && reading) {
            val now=SystemClock.elapsedRealtime()
            if(wake?.isHeld!=true || now-lastWakeRenewal>4*60*1000L) {
                wake?.acquire(10*60*1000L);lastWakeRenewal=now
            }
        }
        else if(wake?.isHeld==true) wake?.release()
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if(wake?.isHeld==true) wake?.release()
        if(activated) { session.onStatus=null;session.serviceEnded(explicitStop) }
        else if(explicitStop) session.serviceEnded(true)
        unregisterReceiver(usbEvents)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
