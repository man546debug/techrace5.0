package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File
import java.util.concurrent.Executors

/** Same picker fallbacks as the working alarm selector, with separate request codes/files. */
class TurboAudioPicker(private val activity: Activity, private val selected: (String, String, String) -> Unit,
                       private val reopen: () -> Unit) {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var visible = false
    private var closed = false
    private var pending: (() -> Unit)? = null
    private var busy = false
    private var selecting = false
    private var currentSlot = "whistle"
    private fun request(slot: String) = if (slot == "whistle") 551 else 552
    private fun permission() = if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
        else android.Manifest.permission.READ_EXTERNAL_STORAGE
    fun start() { visible = true; val action = pending; pending = null; action?.invoke() }
    fun stop() { visible = false }
    fun close() { closed = true; pending = null; executor.shutdown() }
    private fun ui(action: () -> Unit) {
        if (closed || activity.isFinishing || activity.isDestroyed) return
        if (visible) action() else pending = action
    }
    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    @Suppress("DEPRECATION")
    fun choose(slot: String, local: Boolean = false) {
        if (busy || selecting) { toast("Aguarde a seleção do áudio"); return }
        currentSlot = slot
        if (!local) {
            val intents = listOf(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="audio/*" },
                Intent(Intent.ACTION_GET_CONTENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="audio/*" },
                Intent(Intent.ACTION_PICK).apply { setDataAndType(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,"audio/*") },
                Intent(Intent.ACTION_GET_CONTENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="*/*" })
            for (intent in intents) try {
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                activity.startActivityForResult(intent,request(slot)); selecting = true; return
            } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
        }
        browse(slot)
    }
    private fun browse(slot: String) {
        ui {
            if (activity.checkSelfPermission(permission()) != PackageManager.PERMISSION_GRANTED) {
                currentSlot = slot
                activity.requestPermissions(arrayOf(permission()), if (slot=="whistle") 561 else 562)
            } else {
                busy = true
                executor.execute {
                    val entries = mutableListOf<Pair<String,Uri>>()
                    try {
                        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                        activity.contentResolver.query(base,arrayOf("_id","_display_name"),null,null,"_display_name ASC")?.use { cursor ->
                            while(cursor.moveToNext() && entries.size<2000) entries.add((cursor.getString(1) ?: "Áudio") to ContentUris.withAppendedId(base,cursor.getLong(0)))
                        }
                    } catch (_: Exception) {}
                    handler.post {
                        busy = false
                        ui {
                            if (entries.isEmpty()) { toast("Nenhum áudio disponível. Copie um MP3 para Music. Som anterior mantido."); reopen() }
                            else AlertDialog.Builder(activity).setTitle("Áudios do aparelho • Turbo Virtual")
                                .setItems(entries.map { it.first }.toTypedArray()) { _, index -> import(slot,entries[index].second) }
                                .setNegativeButton("Voltar") { _, _ -> reopen() }.setOnCancelListener { reopen() }.show()
                        }
                    }
                }
            }
        }
    }
    fun permissions(code: Int, grants: IntArray): Boolean {
        val slot = when(code) { 561 -> "whistle"; 562 -> "valve"; else -> return false }
        if (grants.isNotEmpty() && grants.all { it==PackageManager.PERMISSION_GRANTED }) browse(slot)
        else ui { toast("Sem permissão. Som anterior mantido."); reopen() }
        return true
    }
    fun result(code: Int, result: Int, intent: Intent?): Boolean {
        val slot = when(code) { 551 -> "whistle"; 552 -> "valve"; else -> return false }
        selecting = false
        val uri = intent?.data
        if (result==Activity.RESULT_OK && uri!=null) import(slot,uri) else ui { reopen() }
        return true
    }
    private fun import(slot: String, uri: Uri) {
        if (busy || closed) return
        busy = true
        toast("Importando áudio do Turbo Virtual…")
        executor.execute {
            var error: String? = null
            var name = "Áudio personalizado"
            var saved: File? = null
            val folder = File(activity.filesDir,"turbo_audio").apply { mkdirs() }
            val temporary = File(folder,"import-${System.nanoTime()}.tmp")
            try {
                activity.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) name=it.getString(0) ?: name }
                var total=0L
                activity.contentResolver.openInputStream(uri)?.use { input -> temporary.outputStream().use { out ->
                    val buffer=ByteArray(16384)
                    while(true) { val n=input.read(buffer); if(n<0) break; total+=n
                        check(total<=20L*1024*1024) { "Limite de 20 MB" }; out.write(buffer,0,n) }
                } } ?: error("Arquivo não pode ser aberto")
                val metadata = MediaMetadataRetriever()
                try {
                    metadata.setDataSource(temporary.absolutePath)
                    val duration=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    check(duration in 100..if(slot=="whistle") 60000L else 10000L) {
                        if(slot=="whistle") "Use áudio de 0,1 a 60 segundos" else "Use efeito de 0,1 a 10 segundos"
                    }
                    check(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)=="yes") { "Arquivo sem áudio" }
                } finally { metadata.release() }
                val destination=File(folder,"$slot-${System.nanoTime()}.audio")
                check(temporary.renameTo(destination)) { "Falha ao importar" }; saved=destination
            } catch(e: Exception) { error=e.message ?: "Áudio inválido" } finally { temporary.delete() }
            val file=saved; val message=error; val label=name
            handler.post {
                busy=false
                if (closed) { file?.delete(); return@post }
                if(file!=null && message==null) selected(slot,file.absolutePath,label)
                ui { if(message!=null) toast("$message. Som anterior mantido."); reopen() }
            }
        }
    }
}
