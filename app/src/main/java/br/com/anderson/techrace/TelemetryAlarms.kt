package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.text.InputType
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

/** Local alerts only: never changes ECU configuration or uses the serial executor. */
class TelemetryAlarms(private val activity: Activity) {
    companion object {
        const val PICK_TEMPERATURE = 531
        const val PICK_RPM = 532
        const val AUDIO_PERMISSION_TEMPERATURE = 541
        const val AUDIO_PERMISSION_RPM = 542
        private const val MAX_AUDIO_BYTES = 20L * 1024 * 1024
    }
    enum class Kind(val key: String, val label: String, val unit: String, val defaultLimit: Int,
                    val range: IntRange) {
        TEMPERATURE("temperature", "Temperatura", "°C", 100, 40..120),
        RPM("rpm", "RPM", "rpm", 6000, 500..15000)
    }
    var onPlaybackActive: ((Boolean) -> Unit)? = null
    private val prefs = activity.getSharedPreferences("techrace_alarms", Activity.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val fileExecutor = Executors.newSingleThreadExecutor()
    private val temperature = ThresholdAlarm(3.0, repeatMs = 60000L)
    private val rpm = ThresholdAlarm(200.0, holdMs = 1000L)
    private val audio = activity.getSystemService(Activity.AUDIO_SERVICE) as AudioManager
    private val queue = linkedSetOf<Kind>()
    private var player: MediaPlayer? = null
    private var playingKind: Kind? = null
    private var enhancer: LoudnessEnhancer? = null
    private var boostUnavailableReported = false
    private val priority = AlarmAudioPriority(audio)
    private var previewVolume: Pair<Kind, Int>? = null
    private var closed = false
    private var visible = false
    private var reopen = false
    private var selecting = false
    private var importBusy = false
    private var browsing = false
    private var pendingBrowse: Pair<Kind, Boolean>? = null
    private val focus = AudioManager.OnAudioFocusChangeListener { if (it < 0) stopSound() }
    private val timeout = Runnable { finishSound() }
    private val stale = Runnable { reset() }
    private fun key(kind: Kind, field: String) = "${kind.key}_$field"
    fun enabled(kind: Kind) = prefs.getBoolean(key(kind, "enabled"), false)
    fun limit(kind: Kind) = prefs.getInt(key(kind, "limit"), kind.defaultLimit)
    fun volume(kind: Kind) = prefs.getInt(key(kind, "volume"), 100).coerceIn(0, maximumVolume(kind))
    fun maximumVolume(kind: Kind) = if (kind == Kind.TEMPERATURE) 200 else 100
    fun soundName(kind: Kind) = prefs.getString(key(kind, "name"), "TechRace • ${kind.label} (incorporado)")!!
    internal fun defaultSound(kind: Kind): Uri = Uri.parse("android.resource://${activity.packageName}/${if (kind == Kind.TEMPERATURE) R.raw.alarm_temperature else R.raw.alarm_rpm}")

    fun update(temperatureC: Int?, rpmValue: Double) {
        handler.removeCallbacks(stale)
        handler.postDelayed(stale, 4000)
        if (temperatureC == null || !enabled(Kind.TEMPERATURE) || temperatureC <= limit(Kind.TEMPERATURE)) {
            queue.remove(Kind.TEMPERATURE)
            if (playingKind == Kind.TEMPERATURE) finishSound()
        }
        if (temperature.update(temperatureC?.toDouble(), enabled(Kind.TEMPERATURE), limit(Kind.TEMPERATURE).toDouble(), SystemClock.elapsedRealtime()))
            announce(Kind.TEMPERATURE)
        if (rpm.update(rpmValue.takeIf { it.isFinite() && it in 0.0..16000.0 }, enabled(Kind.RPM), limit(Kind.RPM).toDouble(), SystemClock.elapsedRealtime()))
            announce(Kind.RPM)
    }
    fun readingFailed() { rpm.invalidatePending() }

    private fun announce(kind: Kind) {
        toast("Alarme: ${kind.label} acima de ${limit(kind)} ${kind.unit}")
        queue.add(kind)
        playNext()
    }
    fun reset() {
        handler.removeCallbacks(stale)
        temperature.reset(); rpm.reset(); stopSound()
    }
    fun start() {
        visible = true
        val pending = pendingBrowse
        if (pending != null) {
            pendingBrowse = null
            browseAudio(pending.first, pending.second)
        } else if (reopen) { reopen = false; showSettings() }
    }
    fun stop() { visible = false; reset() }
    fun close() {
        closed = true
        reset()
        fileExecutor.shutdown()
    }
    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    fun showSettings() {
        if (closed || activity.isFinishing || activity.isDestroyed) return
        if (!visible) { reopen = true; return }
        val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 12, 28, 12) }
        box.addView(TextView(activity).apply {
            text = "Avisos com o app aberto e recebendo leituras reais. Temperatura: aviso imediato ao ultrapassar o limite e repetição a cada 1 minuto enquanto a leitura continuar acima dele. Cada aviso toca por 10 segundos, repetindo o arquivo se necessário. RPM: um aviso por ultrapassagem, por até 10 segundos. O RPM precisa permanecer acima do limite por mais de 1 segundo; picos isolados não acionam o som. Rearma ao cair 3 °C ou 200 rpm abaixo do limite.\n\nA temperatura é a indicada pelo sensor TechRace. Temperatura: 0–100% ajusta o volume; 101–200% acrescenta ganho digital de até +6 dB e usa temporariamente o volume máximo de alarme do Android. O ganho depende do suporte do aparelho; 200% não significa o dobro do volume percebido."
        })
        val checks = mutableMapOf<Kind, CheckBox>()
        val limits = mutableMapOf<Kind, EditText>()
        val volumes = mutableMapOf<Kind, SeekBar>()
        val duckMusic = CheckBox(activity).apply {
            text = "Reduzir música durante o alarme de temperatura e restaurar ao terminar"
            isChecked = prefs.getBoolean("temperature_duck_music", true)
        }
        box.addView(duckMusic)
        val dialog = AlertDialog.Builder(activity).setTitle("Alarmes de temperatura e RPM")
            .setView(ScrollView(activity).apply { addView(box) })
            .setPositiveButton("Salvar", null).setNegativeButton("Fechar", null).create()
        fun save(): Boolean {
            val values = mutableMapOf<Kind, Int>()
            for (kind in Kind.values()) {
                val input = limits.getValue(kind)
                val value = input.text.toString().trim().toIntOrNull()
                if (value == null || value !in kind.range) {
                    input.error = "Use ${kind.range.first} a ${kind.range.last} ${kind.unit}"
                    input.requestFocus(); return false
                }
                values[kind] = value
            }
            val edit = prefs.edit().putBoolean("temperature_duck_music", duckMusic.isChecked)
            for (kind in Kind.values()) {
                edit.putBoolean(key(kind, "enabled"), checks.getValue(kind).isChecked)
                    .putInt(key(kind, "limit"), values.getValue(kind))
                    .putInt(key(kind, "volume"), volumes.getValue(kind).progress)
            }
            if (!edit.commit()) { toast("Não foi possível salvar os alarmes"); return false }
            reset()
            return true
        }
        for (kind in Kind.values()) {
            val check = CheckBox(activity).apply { text = "Ativar alarme de ${kind.label}"; isChecked = enabled(kind) }
            checks[kind] = check; box.addView(check)
            box.addView(TextView(activity).apply { text = "Avisar acima de (${kind.unit})" })
            val input = EditText(activity).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setSingleLine(true); setText(limit(kind).toString())
                contentDescription = "Limite de ${kind.label} em ${kind.unit}"
            }
            limits[kind] = input; box.addView(input)
            val volumeLabel = TextView(activity).apply { text = "Volume de ${kind.label}: ${volume(kind)}%" }
            box.addView(volumeLabel)
            val slider = SeekBar(activity).apply {
                max = maximumVolume(kind); progress = volume(kind)
                contentDescription = "Volume do alarme de ${kind.label}"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        volumeLabel.text = "Volume de ${kind.label}: $value%"
                        if (previewVolume?.first == kind) {
                            previewVolume = kind to value
                            applyGain(value)
                            if (kind == Kind.TEMPERATURE) priority.begin(value > 100, value > 0 && duckMusic.isChecked)
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }
            volumes[kind] = slider; box.addView(slider)
            val name = TextView(activity).apply { text = "Som: ${soundName(kind)}" }
            box.addView(name)
            box.addView(Button(activity).apply {
                text = "Escolher som de ${kind.label}"
                setOnClickListener {
                    if (importBusy || selecting) { toast("Aguarde a seleção do áudio"); return@setOnClickListener }
                    if (save()) {
                        dialog.dismiss()
                        if (!launchPicker(kind) { intent, request ->
                            @Suppress("DEPRECATION")
                            activity.startActivityForResult(intent, request)
                        }) {
                            toast("Abrindo os áudios do aparelho no TechRace")
                            browseAudio(kind, false)
                        }

                    }
                }
            })
            box.addView(Button(activity).apply {
                text = "Áudios do aparelho para ${kind.label}"
                setOnClickListener { if (!importBusy && !browsing && save()) { dialog.dismiss(); browseAudio(kind, false) } }
            })
            box.addView(Button(activity).apply {
                text = "Sons do sistema para ${kind.label}"
                setOnClickListener { if (!importBusy && !browsing && save()) { dialog.dismiss(); browseAudio(kind, true) } }
            })
            box.addView(Button(activity).apply {
                text = "Testar som de ${kind.label}"
                setOnClickListener { stopSound(); previewVolume = kind to slider.progress; queue.add(kind); playNext() }
            })
            box.addView(Button(activity).apply {
                text = "Usar som padrão em ${kind.label}"
                setOnClickListener {
                    stopSound()
                    prefs.edit().remove(key(kind, "file")).remove(key(kind, "name")).apply()
                    name.text = "Som: ${soundName(kind)}"
                }
            })
        }
        box.addView(Button(activity).apply { text = "Parar som"; setOnClickListener { stopSound() } })
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (save()) { toast("Alarmes salvos neste aparelho"); dialog.dismiss() }
            }
        }
        dialog.setOnDismissListener { stopSound() }
        dialog.show()
    }

    /** Try actual launches; some head units cannot resolve document activities at all. */
    internal fun launchPicker(kind: Kind, launch: (Intent, Int) -> Unit): Boolean {
        val request = if (kind == Kind.TEMPERATURE) PICK_TEMPERATURE else PICK_RPM
        val candidates = listOf(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*" },
            Intent(Intent.ACTION_GET_CONTENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*" },
            Intent(Intent.ACTION_PICK).apply { setDataAndType(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio/*") },
            Intent(Intent.ACTION_GET_CONTENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                launch(intent, request)
                selecting = true
                return true
            } catch (_: ActivityNotFoundException) {
                // Try the next installed gallery/file manager, then our own list.
            } catch (_: SecurityException) {
                // Broken/restricted vendor activities must not prevent local selection.
            }
        }
        selecting = false
        return false
    }

    private fun audioPermission() = if (Build.VERSION.SDK_INT >= 33)
        android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE

    fun onRequestPermissionsResult(request: Int, grants: IntArray): Boolean {
        val kind = when (request) {
            AUDIO_PERMISSION_TEMPERATURE -> Kind.TEMPERATURE
            AUDIO_PERMISSION_RPM -> Kind.RPM
            else -> return false
        }
        if (grants.isNotEmpty() && grants.all { it == PackageManager.PERMISSION_GRANTED }) browseAudio(kind, false)
        else showAudioUnavailable(kind, "Sem permissão para acessar os áudios do aparelho. Você ainda pode escolher um som do sistema.")
        return true
    }

    private fun showAudioUnavailable(kind: Kind, message: String) {
        if (closed || activity.isFinishing || activity.isDestroyed) return
        if (!visible) { reopen = true; return }
        AlertDialog.Builder(activity).setTitle("Seleção de áudio")
            .setMessage(message)
            .setPositiveButton("Sons do sistema") { _, _ -> browseAudio(kind, true) }
            .setNegativeButton("Voltar") { _, _ -> showSettings() }
            .setOnCancelListener { showSettings() }.show()
    }

    private fun browseAudio(kind: Kind, system: Boolean) {
        if (closed || activity.isFinishing || activity.isDestroyed) return
        if (!visible) { pendingBrowse = kind to system; return }
        if (!system && activity.checkSelfPermission(audioPermission()) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(audioPermission()),
                if (kind == Kind.TEMPERATURE) AUDIO_PERMISSION_TEMPERATURE else AUDIO_PERMISSION_RPM)
            return
        }
        if (browsing || importBusy) return
        browsing = true
        toast("Procurando áudios…")
        fileExecutor.execute {
            val entries = mutableListOf<Pair<String, Uri>>()
            var failure: String? = null
            try {
                val collection = if (system) MediaStore.Audio.Media.INTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                activity.contentResolver.query(collection,
                    arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME),
                    null, null, MediaStore.Audio.Media.DISPLAY_NAME + " ASC")?.use { cursor ->
                    while (cursor.moveToNext() && entries.size < 2000) {
                        val id = cursor.getLong(0)
                        val name = cursor.getString(1) ?: "Áudio $id"
                        entries.add(name to ContentUris.withAppendedId(collection, id))
                    }
                }
            } catch (e: Exception) { failure = e.message ?: "Lista indisponível" }
            val error = failure
            handler.post {
                browsing = false
                if (closed || activity.isFinishing || activity.isDestroyed) return@post
                if (!visible) { pendingBrowse = kind to system; return@post }
                if (entries.isEmpty() || error != null) {
                    if (system) {
                        toast("Nenhum som do sistema disponível. O som anterior foi mantido.")
                        showSettings()
                    } else showAudioUnavailable(kind, if (error != null)
                        "Não foi possível listar os áudios. O som anterior foi mantido."
                        else "Nenhum áudio encontrado na biblioteca do aparelho. Copie um MP3 para a pasta Music e tente novamente, ou escolha um som do sistema.")
                    return@post
                }
                AlertDialog.Builder(activity)
                    .setTitle("${if (system) "Sons do sistema" else "Áudios do aparelho"} • ${kind.label}")
                    .setItems(entries.map { it.first }.toTypedArray()) { _, index -> importAudio(kind, entries[index].second) }
                    .setNegativeButton("Voltar") { _, _ -> showSettings() }
                    .setOnCancelListener { showSettings() }.show()
            }
        }
    }

    fun onActivityResult(request: Int, result: Int, data: Intent?): Boolean {
        val kind = when (request) {
            PICK_TEMPERATURE -> Kind.TEMPERATURE
            PICK_RPM -> Kind.RPM
            else -> return false
        }
        selecting = false
        val uri = data?.data
        if (result != Activity.RESULT_OK || uri == null) { showSettings(); return true }
        importAudio(kind, uri)
        return true
    }

    private fun importAudio(kind: Kind, uri: Uri) {
        if (importBusy || closed) return
        importBusy = true
        toast("Importando som…")
        fileExecutor.execute {
            var imported: File? = null
            var name = "Áudio selecionado"
            var error: String? = null
            try {
                activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) name = it.getString(0) ?: name
                }
                val dir = File(activity.filesDir, "alarm_audio").apply { mkdirs() }
                val file = File.createTempFile(kind.key, ".audio", dir)
                imported = file
                activity.contentResolver.openInputStream(uri)?.use { source ->
                    file.outputStream().use { dest ->
                        val buffer = ByteArray(8192); var total = 0L
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= MAX_AUDIO_BYTES) { "Escolha um áudio de até 20 MB" }
                            dest.write(buffer, 0, count)
                        }
                        check(total > 0) { "O arquivo de áudio está vazio" }
                    }
                } ?: throw IllegalStateException("Não foi possível abrir o áudio")
                // Decode metadata on the worker, not on the telemetry/UI thread.
                val probe = android.media.MediaMetadataRetriever()
                try {
                    probe.setDataSource(file.absolutePath)
                    check(probe.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") {
                        "O arquivo não contém áudio compatível"
                    }
                } finally { probe.release() }
            } catch (e: Exception) { error = e.message ?: "Áudio incompatível" }
            val file = imported
            val failure = error
            handler.post {
                importBusy = false
                if (closed) { file?.delete(); return@post }
                if (failure != null || file == null) {
                    file?.delete(); toast("Falha ao importar som: ${failure ?: "arquivo indisponível"}")
                } else {
                    val old = prefs.getString(key(kind, "file"), null)
                    val saved = prefs.edit().putString(key(kind, "file"), file.absolutePath)
                        .putString(key(kind, "name"), name).commit()
                    if (saved) { old?.let { File(it).delete() }; toast("Som salvo neste aparelho") }
                    else { file.delete(); toast("Não foi possível salvar o som") }
                }
                if (!activity.isFinishing && !activity.isDestroyed) showSettings()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun playNext() {
        if (player != null || queue.isEmpty() || closed) return
        val kind = queue.first(); queue.remove(kind)
        val percent = previewVolume?.takeIf { it.first == kind }?.second ?: volume(kind)
        if (percent == 0) { previewVolume = null; playNext(); return }
        onPlaybackActive?.invoke(true)
        if (audio.requestAudioFocus(focus, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            toast("Sem acesso ao áudio. Verifique o som do aparelho"); queue.clear(); onPlaybackActive?.invoke(false); return
        }
        val p = MediaPlayer()
        player = p
        playingKind = kind
        try {
            applyGain(percent)
            if (kind == Kind.TEMPERATURE) priority.begin(percent > 100, prefs.getBoolean("temperature_duck_music", true))
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            val path = prefs.getString(key(kind, "file"), null)
            val uri = path?.let { Uri.fromFile(File(it)) } ?: defaultSound(kind)
            p.setDataSource(activity, uri)
            p.isLooping = kind == Kind.TEMPERATURE
            p.setOnPreparedListener {
                if (player === it) {
                    it.start()
                    handler.removeCallbacks(timeout); handler.postDelayed(timeout, 10000)
                }
            }
            p.setOnCompletionListener { if (player === it) finishSound() }
            p.setOnErrorListener { mp, _, _ ->
                if (player === mp) { toast("Não foi possível tocar o alarme. Selecione outro áudio"); finishSound() }
                true
            }
            handler.postDelayed(timeout, 15000) // bounds a player that never finishes preparing
            p.prepareAsync()
        } catch (_: Exception) {
            toast("Não foi possível tocar o alarme. Selecione outro áudio")
            finishSound()
        }
    }
    private fun applyGain(percent: Int) {
        val p = player ?: return
        try {
            val gain = AlarmGain.playerVolume(percent)
            p.setVolume(gain,gain)
            val boost = AlarmGain.boostMillibels(percent)
            if (boost == 0) { enhancer?.release(); enhancer = null }
            else {
                val effect = enhancer ?: LoudnessEnhancer(p.audioSessionId).also { enhancer = it }
                effect.setTargetGain(boost)
                effect.enabled = true
            }
        } catch (_: Exception) {
            try { enhancer?.release() } catch (_: Exception) {}
            enhancer = null
            if (percent > 100 && !boostUnavailableReported) {
                boostUnavailableReported = true
                toast("Este aparelho não disponibilizou o ganho extra. O alarme mantém o volume normal e a prioridade de áudio.")
            }
        }
    }
    @Suppress("DEPRECATION")
    private fun releasePlayer() {
        handler.removeCallbacks(timeout)
        try { enhancer?.release() } catch (_: Exception) {}
        enhancer = null
        player?.let { try { it.release() } catch (_: Exception) {} }
        player = null
        playingKind = null
        priority.end()
        audio.abandonAudioFocus(focus)
    }
    private fun finishSound() { releasePlayer(); previewVolume = null; playNext(); if (player == null && queue.isEmpty()) onPlaybackActive?.invoke(false) }
    fun stopSound() { queue.clear(); previewVolume = null; releasePlayer(); onPlaybackActive?.invoke(false) }
}
