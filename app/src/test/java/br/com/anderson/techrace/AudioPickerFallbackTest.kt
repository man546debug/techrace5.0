package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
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
import org.robolectric.shadows.ShadowContentResolver
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AudioPickerFallbackTest {
    @Test fun missingDocumentsUiFallsBackToGalleryWithoutChangingAlarmKind() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val manager = TelemetryAlarms(c.get())
        try {
            val seen = mutableListOf<String>()
            val launched = manager.launchPicker(TelemetryAlarms.Kind.RPM) { intent, request ->
                seen.add(intent.action!!)
                assertEquals(TelemetryAlarms.PICK_RPM, request)
                if (intent.action == Intent.ACTION_OPEN_DOCUMENT) throw ActivityNotFoundException()
                assertEquals("audio/*", intent.type)
            }
            assertTrue(launched)
            assertEquals(listOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT), seen)
        } finally { manager.close(); c.pause().stop().destroy() }
    }

    @Test fun restrictedAndMissingSelectorsReachLocalFallbackAndPreserveOldSound() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val manager = TelemetryAlarms(c.get())
        try {
            val prefs = c.get().getSharedPreferences("techrace_alarms", 0)
            prefs.edit().putString("temperature_name", "Som anterior").putInt("temperature_volume", 35).commit()
            val seen = mutableListOf<Intent>()
            assertFalse(manager.launchPicker(TelemetryAlarms.Kind.TEMPERATURE) { intent, _ ->
                seen.add(intent)
                if (intent.action == Intent.ACTION_OPEN_DOCUMENT) throw SecurityException("Vendor restriction")
                throw ActivityNotFoundException()
            })
            assertEquals(4, seen.size)
            assertEquals(Intent.ACTION_PICK, seen[2].action)
            assertEquals("*/*", seen[3].type)
            assertEquals("Som anterior", manager.soundName(TelemetryAlarms.Kind.TEMPERATURE))
            assertEquals(35, manager.volume(TelemetryAlarms.Kind.TEMPERATURE))
            assertTrue(manager.onRequestPermissionsResult(TelemetryAlarms.AUDIO_PERMISSION_TEMPERATURE, intArrayOf(-1)))
            assertFalse(manager.onRequestPermissionsResult(410, intArrayOf(0)))
        } finally { manager.close(); c.pause().stop().destroy() }
    }

    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup)
        (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    @Test fun systemSoundsListWorksInsideAppWithoutAnExternalFileSelector() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            ShadowContentResolver.registerProviderInternal("media", object : ContentProvider() {
                override fun onCreate() = true
                override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
                    assertEquals(MediaStore.Audio.Media.INTERNAL_CONTENT_URI, uri)
                    return MatrixCursor(arrayOf("_id", "_display_name")).apply {
                        addRow(arrayOf(1, "Aviso.ogg")); addRow(arrayOf(2, "Campainha.ogg"))
                    }
                }
                override fun getType(uri: Uri) = "audio/ogg"
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
                override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
            })
            val field = MainActivity::class.java.getDeclaredField("telemetryAlarms").apply { isAccessible = true }
            val manager = field.get(c.get()) as TelemetryAlarms
            manager.showSettings(); shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowAlertDialog.getLatestAlertDialog()
            views(dialog.window!!.decorView).filterIsInstance<Button>()
                .single { it.text.toString() == "Sons do sistema para Temperatura" }.performClick()
            val worker = TelemetryAlarms::class.java.getDeclaredField("fileExecutor").apply { isAccessible = true }
                .get(manager) as ExecutorService
            worker.submit {}.get(5, TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            val chooser = ShadowAlertDialog.getLatestAlertDialog()
            assertEquals("Sons do sistema • Temperatura", shadowOf(chooser).title.toString())
            assertEquals(2, chooser.listView.adapter.count)
            assertEquals("Aviso.ogg", chooser.listView.adapter.getItem(0))
            assertNull(shadowOf(c.get()).nextStartedActivityForResult)
            chooser.dismiss()
        } finally { c.pause().stop().destroy() }
    }
}
