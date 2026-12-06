package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.widget.*

/** Local display calibration only; never reads or writes ECU settings. */
class MapCalibrationDialog(private val activity: Activity, private val onSaved: () -> Unit) {
    fun show() {
        val store=MapCalibrationStore(activity)
        val measured=store.measured()
        val box=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL; setPadding(24,12,24,12) }
        fun text(value:String) { box.addView(TextView(activity).apply { text=value }) }
        text("Informe pares medidos: tensão exibida no TechRace (V) e pressão ABSOLUTA exibida no AlfaOBD (mbar). Não use a tensão do AlfaOBD neste campo.\n\nMantenha a mesma condição estável nas duas leituras. Use dois pontos bem afastados; o terceiro é opcional. Os valores de pressão são livres: não é preciso atingir exatamente 0, 500 ou 1000 mbar. 0 mbar absoluto é vácuo total; não invente esse ponto nem force o motor para obtê-lo.")
        text(if(measured==null) "Sem calibração por pontos: permanece a escala anterior, estimativa." else "Calibração por pontos salva neste aparelho.")
        val rows= (0..2).map { i ->
            text("Ponto ${i+1}${if(i==2) " (opcional)" else ""}")
            fun field(label:String,value:Double?):EditText {
                text(label)
                return EditText(activity).apply {
                    hint=label; contentDescription="Ponto ${i+1}: $label"
                    inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    keyListener=android.text.method.DigitsKeyListener.getInstance("0123456789.,")
                    setSingleLine(true); setText(value?.toString() ?: ""); box.addView(this)
                }
            }
            field("Tensão TechRace (V)",measured?.points?.getOrNull(i)?.volts) to
                field("Pressão AlfaOBD (mbar absolutos)",measured?.points?.getOrNull(i)?.mbar)
        }
        text("Faixas: 0 a 2,5 V e 0 a 1200 mbar. Pressão e tensão devem crescer juntas. Intervalo total mínimo: 0,1 V; entre pontos: 0,02 V e 1 mbar.\n\nEntre os pontos: interpolação linear por trecho. Fora deles: extrapolação pelo trecho mais próximo, limitada a 0–1200 mbar; precisão não validada fora da faixa medida.\n\nA calibração vale para o mostrador e o Turbo Virtual. Não altera a tensão recebida, o histórico ou a EEPROM. O painel mantém o mesmo layout e a troca V ↔ mbar pelo toque.")
        val dialog=AlertDialog.Builder(activity).setTitle("Calibração do MAP")
            .setView(ScrollView(activity).apply { addView(box) })
            .setPositiveButton("Salvar",null).setNegativeButton("Cancelar",null)
            .setNeutralButton("Usar escala anterior",null).create()
        fun toast(s:String)=Toast.makeText(activity,s,Toast.LENGTH_LONG).show()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val points=mutableListOf<MapCalibration.Point>()
                var complete=true
                rows.forEachIndexed { i,(v,p) ->
                    val vs=v.text.toString().trim(); val ps=p.text.toString().trim()
                    if(i==2 && vs.isEmpty() && ps.isEmpty()) return@forEachIndexed
                    val volts=vs.replace(',','.').toDoubleOrNull(); val pressure=ps.replace(',','.').toDoubleOrNull()
                    if(volts==null || pressure==null) { complete=false; v.error="Preencha tensão e pressão deste ponto" }
                    else points.add(MapCalibration.Point(volts,pressure))
                }
                if(!complete || !MapCalibration(points.sortedBy { it.volts }).valid()) {
                    toast("Revise os pares: use 2 ou 3 pontos distintos, crescentes e dentro das faixas indicadas.")
                } else if(store.save(points)) { onSaved(); dialog.dismiss(); toast("Calibração MAP salva no aparelho") }
                else toast("Não foi possível salvar. A calibração anterior foi mantida.")
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                AlertDialog.Builder(activity).setTitle("Remover calibração por pontos?")
                    .setMessage("Voltará à escala anterior estimativa. Os dados da ECU não serão alterados.")
                    .setPositiveButton("Remover") { _,_ ->
                        if(store.reset()) { onSaved(); dialog.dismiss() } else toast("Não foi possível remover")
                    }.setNegativeButton("Cancelar",null).show()
            }
        }
        dialog.show()
    }
}
