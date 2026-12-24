package br.com.anderson.techrace

import android.app.AlertDialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AdjustmentEntryTest {
    private fun get(a: MainActivity, name: String): Any? = MainActivity::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(a)
    private fun set(a: MainActivity, name: String, value: Any) {
        if(name=="transport") MonitoringControl.session(a).transport=value as SerialTransport
        else MainActivity::class.java.getDeclaredField(name).apply { isAccessible=true }.set(a,value)
    }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup)
        (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun buttons(d: AlertDialog) = views(d.window!!.decorView).filterIsInstance<Button>().map { it.text.toString() }
    private fun enter(a: MainActivity) { (get(a, "dashboard") as DashboardView).onNavClick!!(DashboardView.Nav.AJUSTES) }
    private fun drain(a: MainActivity) {
        shadowOf(Looper.getMainLooper()).idle() // dispatch confirmation callbacks before the I/O barrier
        (get(a, "ioExecutor") as ExecutorService).submit {}.get(5, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun disconnectedEntryBlocksEditorAndFuelingRemainsInConfiguration() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            enter(c.get())
            val editor = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals("ECU não lida", shadowOf(editor).title.toString())
            assertTrue(buttons(editor).contains("Tentar novamente"))
            assertTrue(buttons(editor).contains("Cancelar"))
            assertFalse(views(editor.window!!.decorView).any { it is android.widget.EditText })
            assertFalse(buttons(editor).any { it.startsWith("Ler programação") })
            editor.dismiss()
            (get(c.get(), "dashboard") as DashboardView).onNavClick!!(DashboardView.Nav.CONFIG)
            val config = ShadowAlertDialog.getLatestAlertDialog()
            val adapter = config.listView.adapter
            val index = (0 until adapter.count).single { adapter.getItem(it).toString() == "Registrar abastecimento" }
            config.listView.performItemClick(null, index, index.toLong())
            assertEquals("Registrar abastecimento", shadowOf(ShadowAlertDialog.getLatestAlertDialog()).title.toString())
        } finally { c.pause().stop().destroy() }
    }

    @Test fun connectedEntryReadsCurrentEcuBeforeOpeningAndDoesNotOverlayLocalDraft() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = c.get()
        val ecu = ModuleSettings.editableDefaults(1.0).raw.copyOf().also { it[14] = 2 }
        val draft = ecu.copyOf().also { it[14] = 20 }
        a.getSharedPreferences("techrace_settings", 0).edit()
            .putString("ecu_settings_draft", TechRaceProtocol.toHex(draft)).commit()
        var pending: ByteArray? = null
        val requests = mutableListOf<ByteArray>()
        try {
            set(a, "connected", true)
            set(a, "transport", object : SerialTransport {
                override fun read(buffer: ByteArray, timeoutMs: Int): Int {
                    val reply = pending ?: return 0
                    reply.copyInto(buffer); pending = null; return reply.size
                }
                override fun write(bytes: ByteArray, timeoutMs: Int) {
                    requests.add(bytes.copyOf())
                    val body = byteArrayOf(0xF3.toByte(), 1) + ecu
                    pending = body + TechRaceProtocol.crc8(body)
                }
                override fun close() {}
            })
            enter(a)
            assertEquals("Ajustes", shadowOf(ShadowAlertDialog.getLatestAlertDialog()).title.toString())
            assertFalse(views(ShadowAlertDialog.getLatestAlertDialog().window!!.decorView).any { it is android.widget.EditText })
            drain(a)
            assertEquals(2, requests.size)
            requests.forEach { assertArrayEquals(TechRaceProtocol.READ_SETTINGS, it) }
            assertArrayEquals(ecu, (get(a, "settingsSnapshot") as ModuleSettings).raw)
            val editor = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals("Ajustar ECU", shadowOf(editor).title.toString())
            assertTrue(buttons(editor).contains("Gravar alterações na central"))
            assertFalse(buttons(editor).any { it.startsWith("Ler programação") })
            editor.dismiss()
        } finally { c.pause().stop().destroy() }
    }

    @Test fun failedAutomaticReadNeverOpensEditorOrReplacesSnapshotWithDefaults() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            set(c.get(), "connected", true) // no transport: read fails immediately
            enter(c.get()); drain(c.get())
            val editor = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals("ECU não lida", shadowOf(editor).title.toString())
            assertTrue(buttons(editor).contains("Tentar novamente"))
            assertFalse(views(editor.window!!.decorView).any { it is android.widget.EditText })
            assertNull(get(c.get(), "settingsSnapshot"))
            editor.dismiss()
        } finally { c.pause().stop().destroy() }
    }
    @Test fun demoModeCannotOpenEcuEditor() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            set(c.get(), "demoMode", true)
            enter(c.get())
            val dialog = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals("ECU não lida", shadowOf(dialog).title.toString())
            assertFalse(views(dialog.window!!.decorView).any { it is android.widget.EditText })
        } finally { c.pause().stop().destroy() }
    }

    @Test fun losingConnectionClosesPreviouslyValidatedEditor() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a = c.get()
            set(a, "connected", true)
            var pending: ByteArray? = null
            set(a, "transport", object : SerialTransport {
                override fun read(buffer: ByteArray, timeoutMs: Int): Int {
                    val reply = pending ?: return 0
                    reply.copyInto(buffer); pending = null; return reply.size
                }
                override fun write(bytes: ByteArray, timeoutMs: Int) {
                    val body = byteArrayOf(0xF3.toByte(), 1) + ModuleSettings.editableDefaults(1.0).raw
                    pending = body + TechRaceProtocol.crc8(body)
                }
                override fun close() {}
            })
            enter(a); drain(a)
            val dialog = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals("Ajustar ECU", shadowOf(dialog).title.toString())
            MainActivity::class.java.getDeclaredMethod("disconnect").apply { isAccessible = true }.invoke(a)
            assertFalse(dialog.isShowing)
        } finally { c.pause().stop().destroy() }
    }

    @Test fun savingOnlyInitialMixturePreservesQuantizedTemperaturesLambdaAndCalibration() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = c.get()
        val ecu = ModuleSettings.editableDefaults(1.0).raw.also {
            it[0] = (it[0].toInt() or 0x10 or 3).toByte()
            it[24] = 49 // 10.29 seconds displayed as 10: must stay raw 49
            it[6] = 77; it[7] = 66; it[23] = 55
        }
        val expected = ecu.copyOf().also { it[14] = 2 }
        var pending: ByteArray? = null
        val writes = mutableListOf<ByteArray>()
        try {
            set(a, "connected", true)
            set(a, "transport", object : SerialTransport {
                override fun read(buffer: ByteArray, timeoutMs: Int): Int {
                    val reply = pending ?: return 0
                    reply.copyInto(buffer); pending = null; return reply.size
                }
                override fun write(bytes: ByteArray, timeoutMs: Int) {
                    val command = bytes[1].toInt() and 255
                    val body = if (command == 4) {
                        writes.add(bytes.copyOf())
                        bytes.copyOfRange(5, bytes.lastIndex).copyInto(ecu, (bytes[3].toInt() and 255) - 1)
                        byteArrayOf(0xF3.toByte(), 4)
                    } else byteArrayOf(0xF3.toByte(), 1) + ecu
                    pending = body + TechRaceProtocol.crc8(body)
                }
                override fun close() {}
            })
            enter(a); drain(a)
            val editor = ShadowAlertDialog.getLatestAlertDialog()
            val label = views(editor.window!!.decorView).filterIsInstance<android.widget.TextView>()
                .single { it.text.toString() == "Mistura inicial (%)" }
            views(label.parent as View).filterIsInstance<android.widget.EditText>().single().setText("3.125")
            views(editor.window!!.decorView).filterIsInstance<Button>()
                .single { it.text.toString() == "Gravar alterações na central" }.performClick()
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            drain(a)
            assertArrayEquals(expected, ecu)
            assertEquals(1, writes.size)
            assertEquals(15, writes.single()[3].toInt())
            assertEquals("Ajustes gravados e conferidos", shadowOf(ShadowAlertDialog.getLatestAlertDialog()).title.toString())
        } finally { c.pause().stop().destroy() }
    }

}
