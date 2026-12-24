package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.os.*
import android.widget.*
import java.io.File
import kotlin.math.*

class TurboVirtual(private val context: Context, private val indicator: (Boolean, Double) -> Unit) {
    private var host: Activity?=context as? Activity
    private val activity: Activity get()=checkNotNull(host) { "A tela não está disponível" }
    private var uiVisible=false
    private var pickerInstance: TurboAudioPicker?=null
    fun attachUi(activity: Activity) { host=activity;uiVisible=true }
    fun hideUi() {
        uiVisible=false; pickerInstance?.stop(); previewUntil=0;previewWhistle=false
    }
    fun detachUi(activity: Activity) {
        if(host===activity) { hideUi();pickerInstance?.close();pickerInstance=null;host=null }
    }

    private val prefs=context.getSharedPreferences("techrace_turbo",0)
    private val model=TurboModel()
    private val audio=TurboAudioEngine(context)
    private val handler=Handler(Looper.getMainLooper())
    private var visible=false
    private var closed=false
    private var blocked=false
    private var lastSample=0L
    private var output=TurboModel.Output(0.0,.7,false)
    private var renderBoost=0.0
    private var previewUntil=0L
    private var previewWhistle=false
    private var config=readConfig()
    private var reopen=false
    private val noisy=object: BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { failed(); audio.stop() }
    }
    val picker: TurboAudioPicker get()=pickerInstance ?: createPicker().also { pickerInstance=it }
    private fun createPicker()=TurboAudioPicker(activity, { slot,path,name ->
        val old=prefs.getString("${slot}_file",null)
        val edit = prefs.edit().putString("${slot}_file",path).putString("${slot}_name",name)
        if(slot == "valve") edit.putInt("model",4)
        if(edit.commit()) {
            config=readConfig()
            old?.let { File(it).takeIf { f -> f.parentFile==File(context.filesDir,"turbo_audio") }?.delete() }
        } else File(path).delete()
    }, { showSettings() })

    /** Select the approved natural built-in sound once; keep explicit custom audio selections. */
    private fun valveModel(): Int {
        val current=prefs.getInt("model",0)
        if(prefs.getBoolean("natural_sound_706",false)) return current
        val selected=if(current==4) 4 else 0
        prefs.edit().putInt("model",selected).putBoolean("natural_sound_706",true).commit()
        return selected
    }
    fun readConfig() = TurboConfig(
        enabled=prefs.getBoolean("enabled",false), whistle=prefs.getBoolean("whistle",true), valve=prefs.getBoolean("valve",true),
        whistleVolume=prefs.getInt("whistleVolume",50), valveVolume=prefs.getInt("valveVolume",50),
        startRpm=prefs.getInt("startRpm",1500), minMap=prefs.getInt("minMap",750), sensitivity=prefs.getInt("sensitivity",50),
        intensity=prefs.getInt("intensity",70), fillMs=prefs.getInt("fillMs",900), decayMs=prefs.getInt("decayMs",600),
        cooldownMs=prefs.getInt("cooldownMs",1500), model=valveModel(), indicator=prefs.getBoolean("indicator",false),
        mapZeroVolts=prefs.getFloat("mapZeroVolts",0f).toDouble(),map1000Volts=prefs.getFloat("map1000Volts",2.5f).toDouble(),
        mapCalibration=MapCalibrationStore(context).scale())
    fun calibrationChanged() { config=readConfig(); failed() }
    fun start() {
        if(host!=null) { uiVisible=true;picker.start() }
        if(visible) { if(reopen && uiVisible) { reopen=false;showSettings() };return }
        visible=true
        if(config.enabled && config.valve) audio.prepareValves()
        if (Build.VERSION.SDK_INT>=33) context.registerReceiver(noisy,IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED)
        else { @Suppress("DEPRECATION") context.registerReceiver(noisy,IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }
        handler.removeCallbacks(tick)
        if(config.enabled) handler.post(tick)
        if(reopen) { reopen=false; showSettings() }
    }
    fun stop() {
        visible=false; pickerInstance?.stop(); handler.removeCallbacks(tick); failed(); audio.stop()
        try { context.unregisterReceiver(noisy) } catch (_: Exception) {}
    }
    fun close() { closed=true; stop(); pickerInstance?.close(); audio.close() }
    fun alarm(active: Boolean) { blocked=active; audio.setAlarmMuted(active) }
    fun failed() {
        model.reset(); output=TurboModel.Output(0.0,.7,false); lastSample=0; previewUntil=0
        audio.fadeValve()
        if(visible && (renderBoost>.01 || config.enabled)) schedule()
        indicator(config.indicator,0.0)
    }
    fun update(data: TechRaceLiveData) {
        if(!visible || !config.enabled) return
        lastSample=SystemClock.elapsedRealtime()
        output=model.update(data.rpm,config.mapEstimate(data.mapVoltage),data.injectionMs,lastSample,config)
        if(output.blowOff && !blocked) audio.valve(config.model,config.valveVolume,prefs.getString("valve_file",null))
        schedule()
    }
    private fun schedule() { handler.removeCallbacks(tick); if(visible && !closed) handler.post(tick) }
    private val tick=object: Runnable {
        override fun run() {
            if(!visible || closed) return
            val now=SystemClock.elapsedRealtime()
            val preview=previewWhistle && now<previewUntil
            if(lastSample!=0L && now-lastSample>4000) { model.reset(); output=TurboModel.Output(0.0,.7,false); lastSample=0 }
            val target=if(preview) 65.0 else if(config.enabled && lastSample!=0L && !output.lifting) output.boost else 0.0
            renderBoost += (target-renderBoost)*(if(output.lifting && !preview) .5 else .16)
            if(abs(renderBoost)<.01) renderBoost=0.0
            audio.update(if((config.whistle && config.enabled)||preview) renderBoost else 0.0,
                if(preview) 1.4 else output.pitch,config.whistleVolume,prefs.getString("whistle_file",null))
            indicator(config.indicator,if(preview) 0.0 else renderBoost)
            if(config.enabled || renderBoost>0.0 || now<previewUntil) handler.postDelayed(this,40)
        }
    }
    private fun toast(s: String)=Toast.makeText(context,s,Toast.LENGTH_LONG).show()
    fun showSettings() {
        if(closed) return
        if(!uiVisible || host==null) { reopen=true; return }
        val c=readConfig()
        val box=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL; setPadding(24,10,24,10) }
        box.addView(TextView(activity).apply { text="Turbo Sound System • simulação sonora, sem alteração da ECU.\nMAP em mbar é ESTIMADO pela escala ajustável em Calibração do MAP; o protocolo só informa volts. Não representa pressão real de turbo.\nFunciona com o monitoramento ativo, inclusive em segundo plano, e leituras reais. Alarmes têm prioridade. Os testes tocam mesmo com o simulador desativado." })
        val checks=mutableMapOf<String,CheckBox>()
        fun check(key:String,label:String,value:Boolean) { checks[key]=CheckBox(activity).apply { text=label; isChecked=value; box.addView(this) } }
        check("enabled","Ativar Turbo Virtual",c.enabled); check("whistle","Ativar assobio da turbina",c.whistle)
        check("valve","Ativar espirro da válvula",c.valve); check("indicator","Mostrar barra Turbo Virtual • SIMULAÇÃO",c.indicator)
        val sliders=mutableMapOf<String,Pair<SeekBar,Int>>()
        fun slider(key:String,label:String,value:Int,min:Int,max:Int,unit:String) {
            val text=TextView(activity).apply { this.text="$label: $value $unit" }; box.addView(text)
            val bar=SeekBar(activity).apply { this.max=max-min; progress=(value-min).coerceIn(0,max-min)
                contentDescription=label
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b:SeekBar?,p:Int,user:Boolean) { text.text="$label: ${p+min} $unit" }
                    override fun onStartTrackingTouch(b:SeekBar?) {}; override fun onStopTrackingTouch(b:SeekBar?) {}
                }) }
            sliders[key]=bar to min; box.addView(bar)
        }
        slider("whistleVolume","Volume do assobio",c.whistleVolume,0,100,"%")
        slider("valveVolume","Volume do espirro",c.valveVolume,0,100,"%")
        slider("startRpm","Rotação inicial",c.startRpm,1000,3500,"RPM")
        slider("minMap","MAP mínimo estimado",c.minMap,400,950,"mbar")
        slider("sensitivity","Sensibilidade do espirro",c.sensitivity,0,100,"%")
        slider("intensity","Intensidade",c.intensity,0,100,"%")
        slider("fillMs","Tempo de enchimento (menor = mais rápido)",c.fillMs,200,3000,"ms")
        slider("decayMs","Tempo de redução do assobio",c.decayMs,150,2500,"ms")
        slider("cooldownMs","Intervalo mínimo entre espirros",c.cooldownMs,500,5000,"ms")
        val models=listOf("Natural • áudio aprovado","Flutter • Stutututu","Aguda • estilo SSQV (síntese original)","Esportivo curto","Áudio personalizado")
        box.addView(TextView(activity).apply { text="Modelo da válvula" })
        val selectedModel=Spinner(activity).apply { adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_dropdown_item,models); setSelection(c.model.coerceIn(0,4)) }
        box.addView(selectedModel)
        box.addView(TextView(activity).apply { text="A escala de pressão é ajustada em Configurações → Calibração do MAP. A mesma escala é usada no painel e nesta simulação." })
        val dialog=AlertDialog.Builder(activity).setTitle("Turbo Virtual")
            .setView(ScrollView(activity).apply { addView(box) }).setPositiveButton("Salvar",null).setNegativeButton("Fechar",null).create()
        fun save(checkCustom:Boolean = true):Boolean {
            if(checkCustom && selectedModel.selectedItemPosition==4 && prefs.getString("valve_file",null)==null) {
                toast("Selecione um áudio de espirro personalizado primeiro."); return false
            }
            val edit=prefs.edit()
            checks.forEach { (key,v)->edit.putBoolean(key,v.isChecked) }
            sliders.forEach { (key,v)->edit.putInt(key,v.first.progress+v.second) }
            edit.putInt("model",selectedModel.selectedItemPosition)
            if(!edit.commit()) { toast("Não foi possível salvar o Turbo Virtual"); return false }
            config=readConfig(); failed()
            if(config.enabled && config.valve) audio.prepareValves()
            schedule(); return true
        }
        for ((slot,label) in listOf("whistle" to "assobio","valve" to "espirro")) {
            val name=TextView(activity).apply { text="Áudio de $label: ${prefs.getString("${slot}_name","original incorporado")}" }; box.addView(name)
            fun button(text:String,action:()->Unit) { box.addView(Button(activity).apply { this.text=text; setOnClickListener { action() } }) }
            button("Selecionar áudio de $label") { if(save(false)) { dialog.dismiss(); picker.choose(slot) } }
            button("Áudios do aparelho para $label") { if(save(false)) { dialog.dismiss(); picker.choose(slot,true) } }
            button("Usar áudio original de $label") {
                val old = prefs.getString("${slot}_file",null)
                prefs.edit().remove("${slot}_file").remove("${slot}_name").commit()
                old?.let { File(it).takeIf { f -> f.parentFile == File(context.filesDir,"turbo_audio") }?.delete() }
                name.text="Áudio de $label: original incorporado"
                if(slot=="valve" && selectedModel.selectedItemPosition==4) selectedModel.setSelection(0)
                audio.stop()
            }
        }
        box.addView(Button(activity).apply { text="Testar assobio (3 segundos)"; setOnClickListener {
            if(save()) { previewWhistle=true; previewUntil=SystemClock.elapsedRealtime()+3000; schedule() }
        } })
        box.addView(Button(activity).apply { text="Testar espirro"; setOnClickListener {
            if(save()) audio.valve(config.model,config.valveVolume,prefs.getString("valve_file",null))
        } })
        box.addView(Button(activity).apply { text="Restaurar configurações de fábrica"; setOnClickListener {
            AlertDialog.Builder(activity).setTitle("Restaurar Turbo Virtual?")
                .setMessage("Somente as preferências do Turbo Virtual serão restauradas. O simulador ficará desativado.")
                .setPositiveButton("Restaurar") { _,_->
                    audio.stop()
                    File(context.filesDir,"turbo_audio").listFiles()?.forEach { it.delete() }
                    val oldZero=prefs.getFloat("mapZeroVolts",0f); val oldFull=prefs.getFloat("map1000Volts",2.5f)
                    prefs.edit().clear().putFloat("mapZeroVolts",oldZero).putFloat("map1000Volts",oldFull).commit(); config=readConfig(); failed(); dialog.dismiss(); showSettings()
                }
                .setNegativeButton("Cancelar",null).show()
        } })
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if(save()) dialog.dismiss() } }
        dialog.setOnDismissListener { previewUntil=0; previewWhistle=false; schedule() }
        dialog.show()
    }
}
