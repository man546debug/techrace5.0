package br.com.anderson.techrace

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowMediaPlayer
import java.time.Duration
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class BackgroundMonitoringTest {
    private val app: TechRaceApplication get()=RuntimeEnvironment.getApplication() as TechRaceApplication
    private fun prefs()=app.getSharedPreferences("techrace_settings",0)
    private fun savedReader() {
        prefs().edit().putBoolean("connection_wanted",true).putBoolean("resume_reading",true)
            .putBoolean("monitor_service_wanted",true).putBoolean("auto_reconnect",true)
            .putString("connection_type","usb").putString("last_connection_type","usb")
            .putInt("last_usb_vid",1027).putInt("last_usb_pid",24577).commit()
    }
    private class Reader(var broken:Boolean=false):SerialTransport {
        val commands=mutableListOf<ByteArray>();var closes=0;private var reply:ByteArray?=null
        override fun read(buffer:ByteArray,timeoutMs:Int):Int {
            if(broken) throw java.io.IOException("módulo sem energia")
            val bytes=reply ?: return 0
            val n=minOf(5,bytes.size);bytes.copyInto(buffer,0,0,n)
            reply=bytes.drop(n).toByteArray().takeIf { it.isNotEmpty() }
            return n
        }
        override fun write(bytes:ByteArray,timeoutMs:Int) {
            commands.add(bytes.copyOf())
            val body=byteArrayOf(0xF3.toByte(),0,0x4C,0x1D,0xF4.toByte(),1,0,12,0,80,120,40)
            reply=body+TechRaceProtocol.crc8(body)
        }
        override fun close() { closes++ }
    }
    private fun pump(session:MonitorSession,steps:Int=1) {
        repeat(steps) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            session.ioExecutor.submit {}.get(5,TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
    private fun stop(session:MonitorSession) {
        session.onServiceStopped=null;session.leaveUi();session.serviceEnded(false)
        session.ioExecutor.submit {}.get(5,TimeUnit.SECONDS)
    }
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    @Test fun readsAndExportsInBackgroundWithoutEverCreatingADashboardOrSendingAnEcuWrite() {
        savedReader();val session=app.monitor;val reader=Reader();var opens=0
        session.openTransport={ _,_-> opens++;reader }
        try {
            session.serviceStarted();pump(session,5)
            assertFalse(session.uiOwner);assertNotNull(session.lastData);assertTrue(session.csvRows.size>=2)
            assertEquals(1,opens);assertEquals(0,reader.closes)
            reader.commands.forEach { assertArrayEquals(TechRaceProtocol.READ_LIVE_10,it) }
            session.csvRows.forEach { assertFalse(TelemetrySample.fromCsv(it).demo) }
        } finally { stop(session) }
        assertEquals(1,reader.closes)
    }
    @Test fun minimizingDestroyingAndReopeningDashboardReusesTheSameTransportAndHistory() {
        savedReader();val session=app.monitor;val reader=Reader();var opens=0
        session.transport=reader;session.opened(ConnectionTarget("usb",1027,24577))
        session.openTransport={ _,_-> opens++;Reader() }
        val first=Robolectric.buildActivity(MainActivity::class.java).setup()
        session.serviceStarted()
        try {
            pump(session,2)
            first.pause().stop().destroy()
            assertFalse(session.uiOwner);assertSame(reader,session.transport)
            val before=session.csvRows.size;pump(session,3)
            assertTrue(session.csvRows.size>before);assertEquals(0,reader.closes)
            assertNull(TelemetryAlarms::class.java.getDeclaredField("host").apply { isAccessible=true }.get(session.alarms))
            assertNull(TurboVirtual::class.java.getDeclaredField("host").apply { isAccessible=true }.get(session.turbo))
            val next=Robolectric.buildActivity(MainActivity::class.java).setup()
            try {
                assertTrue(session.uiOwner);assertSame(reader,session.transport);assertEquals(0,opens)
                assertTrue(MainActivity::class.java.getDeclaredField("connected").apply { isAccessible=true }.getBoolean(next.get()))
                pump(session,2)
                reader.commands.forEach { assertArrayEquals(TechRaceProtocol.READ_LIVE_10,it) }
            } finally { next.pause().stop().destroy() }
        } finally { stop(session) }
    }
    @Test fun backgroundRecoveryOnlyReopensRememberedReaderAndNeverReplaysProgramming() {
        savedReader();val session=app.monitor;val bad=Reader(true);val good=Reader();var opens=0
        session.openTransport={ t,_->
            assertEquals(ConnectionTarget("usb",1027,24577),t)
            if(opens++==0) bad else good
        }
        try {
            session.serviceStarted();pump(session,22)
            assertEquals(2,opens);assertEquals(1,bad.closes);assertNotNull(session.lastData)
            assertTrue(good.commands.isNotEmpty());good.commands.forEach { assertArrayEquals(TechRaceProtocol.READ_LIVE_10,it) }
        } finally { stop(session) }
    }
    @Test fun aCancelledBackgroundConnectionCannotReplaceTheForegroundOwner() {
        savedReader();val session=app.monitor;val reader=Reader()
        val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
        session.openTransport={ _,_-> entered.countDown();release.await(5,TimeUnit.SECONDS);reader }
        try {
            session.serviceStarted();shadowOf(Looper.getMainLooper()).idle()
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            session.attachUi();release.countDown()
            session.ioExecutor.submit {}.get(5,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle()
            assertNull(session.transport);assertEquals(1,reader.closes);assertTrue(reader.commands.isEmpty())
        } finally { release.countDown();stop(session) }
    }
    @Test fun manualDisconnectAndPausedReadingAreRespectedInBackground() {
        savedReader();val session=app.monitor;val reader=Reader();var opens=0
        session.openTransport={ _,_-> opens++;reader }
        prefs().edit().putBoolean("connection_wanted",false).commit()
        try {
            session.serviceStarted();pump(session,10);assertEquals(0,opens)
            prefs().edit().putBoolean("connection_wanted",true).putBoolean("resume_reading",false).commit()
            pump(session,10);assertEquals(1,opens);assertTrue(reader.commands.isEmpty())
            prefs().edit().putBoolean("resume_reading",true).commit();pump(session,6)
            assertTrue(reader.commands.isNotEmpty())
        } finally { stop(session) }
    }
    @Test fun startupSwitchesPersistIndependentlyAndCancelDoesNotSave() {
        val ctrl=Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val settings=StartupSettings(ctrl.get());assertFalse(settings.withAndroid);assertFalse(settings.minimized)
            settings.show(ctrl.get()) {}
            var dialog=ShadowAlertDialog.getLatestAlertDialog()
            var switches=views(dialog.window!!.decorView).filterIsInstance<Switch>()
            assertEquals(2,switches.size);switches[0].isChecked=true;switches[1].isChecked=true
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            assertFalse(settings.withAndroid);assertFalse(settings.minimized)
            settings.show(ctrl.get()) {};dialog=ShadowAlertDialog.getLatestAlertDialog()
            switches=views(dialog.window!!.decorView).filterIsInstance<Switch>()
            switches[0].isChecked=true;switches[1].isChecked=true
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(dialog.isShowing)
            assertTrue(StartupSettings(app).withAndroid);assertTrue(StartupSettings(app).minimized)
            settings.setWithAndroid(false)
            assertFalse(StartupSettings(app).withAndroid);assertTrue(StartupSettings(app).minimized)
        } finally { ctrl.pause().stop().destroy() }
    }
    @Test fun bootHonorsOptInAndMinimizedBootDoesNotOpenActivity() {
        val shadow=shadowOf(app);val receiver=StartupReceiver()
        receiver.onReceive(app,Intent(Intent.ACTION_BOOT_COMPLETED));assertNull(shadow.nextStartedService)
        StartupSettings(app).setWithAndroid(true);StartupSettings(app).setMinimized(true)
        receiver.onReceive(app,Intent("unrelated"));assertNull(shadow.nextStartedService)
        receiver.onReceive(app,Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(ComponentName(app,MonitoringService::class.java),shadow.nextStartedService.component)
        assertNull(shadow.nextStartedActivity)
        assertTrue(prefs().getBoolean("monitor_service_wanted",false))
    }
    @Test fun launcherCanStartMinimizedWhileNotificationAlwaysOpensPanel() {
        StartupSettings(app).setMinimized(true)
        val ctrl=Robolectric.buildActivity(SplashActivity::class.java).setup()
        try {
            assertTrue(ctrl.get().isFinishing)
            assertEquals(ComponentName(app,MonitoringService::class.java),shadowOf(app).nextStartedService.component)
            assertNull(shadowOf(ctrl.get()).nextStartedActivity)
            val notification=MonitoringControl.notification(app,"Monitorando")
            notification.contentIntent.send()
            val open=shadowOf(app).nextStartedActivity
            assertEquals(ComponentName(app,MainActivity::class.java),open.component)
            assertEquals(MonitoringControl.SHOW_PANEL,open.action)
        } finally { ctrl.pause().stop().destroy() }
    }
    @Test fun foregroundServiceHasOpenAndStopActionsAndStopClosesTheReader() {
        savedReader();val session=app.monitor;val reader=Reader()
        session.transport=reader;session.opened(ConnectionTarget("usb",1027,24577))
        val ctrl=Robolectric.buildService(MonitoringService::class.java).create().startCommand(0,1)
        val service=ctrl.get()
        assertTrue(session.serviceActive)
        val notification=shadowOf(service).lastForegroundNotification
        assertEquals(2,notification.actions.size)
        service.onStartCommand(Intent(service,MonitoringService::class.java).setAction(MonitoringService.STOP),0,2)
        ctrl.destroy();session.ioExecutor.submit {}.get(5,TimeUnit.SECONDS)
        assertFalse(session.serviceActive);assertNull(session.transport);assertEquals(1,reader.closes)
        assertFalse(prefs().getBoolean("connection_wanted",true));assertFalse(prefs().getBoolean("monitor_service_wanted",true))
    }
    @Test @Config(sdk=[34]) fun missingDevicePermissionDefersBootInsteadOfCrashingOrShowingAPermissionDialog() {
        StartupSettings(app).setWithAndroid(true);StartupSettings(app).setMinimized(true)
        StartupReceiver().onReceive(app,Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowOf(app).nextStartedService)
        assertNotNull(prefs().getString("monitor_start_error",null))
        assertNull(shadowOf(app).nextStartedActivity)
    }
    @Test @Config(sdk=[35]) fun bluetoothPermissionAllowsModernMinimizedBootWithConnectedDeviceServiceType() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.POST_NOTIFICATIONS)
        StartupSettings(app).setWithAndroid(true);StartupSettings(app).setMinimized(true)
        StartupReceiver().onReceive(app,Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(ComponentName(app,MonitoringService::class.java),shadowOf(app).nextStartedService.component)
        assertNull(shadowOf(app).nextStartedActivity)
        val ctrl=Robolectric.buildService(MonitoringService::class.java).create().startCommand(0,1)
        try { assertTrue(app.monitor.serviceActive);assertNotNull(shadowOf(ctrl.get()).lastForegroundNotification) }
        finally { ctrl.destroy() }
    }
    @Test @Config(sdk=[33]) fun deniedNotificationsKeepLauncherAccessibleForConfiguration() {
        StartupSettings(app).setMinimized(true)
        val ctrl=Robolectric.buildActivity(SplashActivity::class.java).setup()
        try {
            assertFalse(ctrl.get().isFinishing)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
            assertEquals(ComponentName(app,MainActivity::class.java),shadowOf(ctrl.get()).nextStartedActivity.component)
        } finally { ctrl.pause().stop().destroy() }
    }
    @Test fun nonMinimizedLegacyBootCanOpenPanelAndStillStartsMonitoring() {
        StartupSettings(app).setWithAndroid(true)
        StartupReceiver().onReceive(app,Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(ComponentName(app,MonitoringService::class.java),shadowOf(app).nextStartedService.component)
        assertEquals(ComponentName(app,MainActivity::class.java),shadowOf(app).nextStartedActivity.component)
    }
    @Test fun rpmConfirmationSurvivesHidingUiAndWorksWithoutAnActivity() {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(800,0) }
        app.getSharedPreferences("techrace_alarms",0).edit().putBoolean("rpm_enabled",true).putInt("rpm_limit",3000).commit()
        val alarms=app.monitor.alarms;val signals=mutableListOf<Boolean>()
        alarms.onPlaybackActive={ signals.add(it) }
        try {
            alarms.update(null,4000.0);assertTrue(signals.isEmpty())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));alarms.hideUi()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(501));alarms.update(null,4000.0)
            assertTrue(signals.contains(true))
        } finally { alarms.reset() }
    }
}
