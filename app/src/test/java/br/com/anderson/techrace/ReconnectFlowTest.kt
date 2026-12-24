package br.com.anderson.techrace

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConfiguration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Looper
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowUsbManager
import org.robolectric.util.ReflectionHelpers

@Implements(UsbManager::class)
class PermissionUsbManager : ShadowUsbManager() {
    var requests = 0
    @Implementation fun requestPermission(device: UsbDevice, pendingIntent: PendingIntent) { requests++ }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], shadows = [PermissionUsbManager::class])
class ReconnectFlowTest {
    private fun call(activity: MainActivity, name: String, vararg args: Any) {
        MainActivity::class.java.declaredMethods.single { it.name == name }.apply { isAccessible = true }
            .invoke(activity, *args)
    }
    private fun get(activity: MainActivity, name: String): Any? =
        MainActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(activity)
    private fun set(activity: MainActivity, name: String, value: Any) {
        if(name=="transport") MonitoringControl.session(activity).transport=value as SerialTransport
        else MainActivity::class.java.getDeclaredField(name).apply { isAccessible=true }.set(activity,value)
    }
    private fun drain(activity: MainActivity) {
        (get(activity, "ioExecutor") as ExecutorService).submit {}.get(5, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun usb(): UsbDevice = ReflectionHelpers.newInstance(UsbDevice::class.java).apply {
        ReflectionHelpers.setField(this, "mName", "/dev/bus/usb/001/002")
        ReflectionHelpers.setField(this, "mVendorId", 0x0403)
        ReflectionHelpers.setField(this, "mProductId", 0x6001)
        ReflectionHelpers.setField(this, "mConfigurations", emptyArray<UsbConfiguration>())
    }

    @Test fun threeLiveFailuresCloseTransportAndRecoverWithoutSendingProgrammingCommands() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        var closes = 0
        var writes = 0
        try {
            val serial = object : SerialTransport {
                override fun read(buffer: ByteArray, timeoutMs: Int): Int = throw java.io.IOException("power off")
                override fun write(bytes: ByteArray, timeoutMs: Int) { writes++ }
                override fun close() { closes++ }
            }
            call(activity, "connectionOpened", ConnectionTarget("usb", 0x0403, 0x6001))
            set(activity, "transport", serial)
            repeat(3) { call(activity, "pollOnce"); drain(activity) }
            drain(activity)
            assertFalse(get(activity, "connected") as Boolean)
            assertTrue((get(activity, "recovery") as ConnectionRecovery).recovering)
            assertEquals(1, closes)
            assertEquals(0, writes)
            assertTrue((get(activity, "dashboard") as DashboardView).connectionStatus!!.contains("RECONECTAR"))
            call(activity, "attemptReconnect") // unplugged bus: wait, never replay writes
            assertEquals(0, writes)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun savedDeviceRestoresOnNextLaunchButManualDisconnectIsRespected() {
        val first = Robolectric.buildActivity(MainActivity::class.java).setup()
        set(first.get(), "desiredReading", false)
        call(first.get(), "connectionOpened", ConnectionTarget("usb", 0x0403, 0x6001))
        first.pause().stop().destroy()
        val next = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = next.get()
            val recovery = get(activity, "recovery") as ConnectionRecovery
            assertTrue(recovery.recovering)
            assertEquals(ConnectionTarget("usb", 0x0403, 0x6001), recovery.target)
            assertFalse(get(activity, "desiredReading") as Boolean)
            call(activity, "disconnect")
            call(activity, "attemptReconnect")
            assertFalse(recovery.recovering)
            assertFalse(activity.getSharedPreferences("techrace_settings", 0).getBoolean("connection_wanted", true))
        } finally { next.pause().stop().destroy() }
        val stopped = Robolectric.buildActivity(MainActivity::class.java).setup()
        try { assertFalse((get(stopped.get(), "recovery") as ConnectionRecovery).recovering) }
        finally { stopped.pause().stop().destroy() }
    }

    @Test fun usbPermissionIsRequestedOnceAndDenialStopsRecovery() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            val device = usb()
            val manager = activity.getSystemService(Context.USB_SERVICE) as UsbManager
            val shadow = Shadow.extract<PermissionUsbManager>(manager)
            call(activity, "requestDevice", device)
            call(activity, "requestDevice", device)
            assertEquals(1, shadow.requests)
            (get(activity, "receiver") as BroadcastReceiver).onReceive(activity,
                Intent("br.com.anderson.techrace.USB_PERMISSION").putExtra(UsbManager.EXTRA_DEVICE, device)
                    .putExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
            call(activity, "attemptReconnect")
            assertEquals(1, shadow.requests)
            assertFalse((get(activity, "recovery") as ConnectionRecovery).recovering)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun reenablingRecoveryWhileConnectedWaitsForAnActualDrop() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            call(activity, "connectionOpened", ConnectionTarget("usb", 0x0403, 0x6001))
            val recovery = get(activity, "recovery") as ConnectionRecovery
            recovery.stop()
            call(activity, "restoreRecovery")
            assertFalse(recovery.recovering)
            call(activity, "connectionLost", "power off")
            assertTrue(recovery.recovering)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun existingUsbPermissionIsReusedWithoutAnotherSystemPrompt() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        try {
            val device = usb()
            val manager = activity.getSystemService(Context.USB_SERVICE) as UsbManager
            val shadow = Shadow.extract<PermissionUsbManager>(manager)
            shadow.addOrUpdateUsbDevice(device, true)
            call(activity, "requestDevice", device)
            drain(activity) // incomplete fake hardware may fail to open; no permission request is allowed
            assertEquals(0, shadow.requests)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun usbDefaultApplicationLaunchForwardsDeviceAndReusesExistingDashboard() {
        val device = usb()
        val controller = Robolectric.buildActivity(SplashActivity::class.java,
            Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED).putExtra(UsbManager.EXTRA_DEVICE, device)).setup()
        try {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
            val forwarded = shadowOf(controller.get()).nextStartedActivity
            assertEquals(UsbManager.ACTION_USB_DEVICE_ATTACHED, forwarded.action)
            assertEquals(device, forwarded.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE))
            assertTrue(forwarded.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
            val info = controller.get().packageManager.getActivityInfo(
                android.content.ComponentName(controller.get(), SplashActivity::class.java), 128)
            assertEquals(R.xml.device_filter, info.metaData.getInt(UsbManager.ACTION_USB_DEVICE_ATTACHED))
        } finally { controller.pause().stop().destroy() }
    }
}
