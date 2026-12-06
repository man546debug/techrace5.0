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
        text("Como preencher:\n1. Com a leitura estável, anote os VOLTS mostrados no painel do TechRace.\n2. No scanner OBD, consulte a pressão do coletor em mbar e informe na mesma medição.\n3. Repita em outra pressão e toque em Salvar.\n\nNão precisa atingir um valor exato de pressão. Digite o valor que o scanner OBD realmente mostrar.")
        text(if(measured==null) "Valores pré-preenchidos são ESTIMATIVAS da escala atual. Substitua pelas suas leituras antes de calibrar. Abrir esta tela não altera a calibração." else "Suas medições salvas estão preenchidas abaixo. Altere somente o que deseja corrigir.")
        val scale=store.scale()
        val first=scale.points.first(); val last=scale.points.last()
        fun suggested(fraction:Double)=MapCalibration.Point(
            kotlin.math.round((first.volts+(last.volts-first.volts)*fraction)*1000)/1000,
            kotlin.math.round(first.mbar+(last.mbar-first.mbar)*fraction))
        val initial=measured?.points ?: listOf(suggested(.30),suggested(.95))
        val midpoint=MapCalibration.Point((initial[0].volts+initial[1].volts)/2,
            (initial[0].mbar+initial[1].mbar)/2)
        val third=CheckBox(activity).apply {
            text="Usar terceira medição (opcional)"; isChecked=measured?.points?.size==3
        }
        val rows= (0..2).map { i ->
            if(i==2) box.addView(third)
            text("Medição ${i+1}${if(i==2) " • opcional" else ""}")
            val point=initial.getOrNull(i) ?: midpoint
            fun field(label:String,value:Double):EditText {
                text(label)
                return EditText(activity).apply {
                    hint=label; contentDescription="Medição ${i+1}: $label"
                    inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    keyListener=android.text.method.DigitsKeyListener.getInstance("0123456789.,")
                    setSingleLine(true); setText(value.toString()); box.addView(this)
                    if(i==2) isEnabled=third.isChecked
                }
            }
            field("Volts no TechRace (V)",point.volts) to
                field("Pressão no scanner OBD (mbar)",point.mbar)
        }
        third.setOnCheckedChangeListener { _,checked ->
            rows[2].first.isEnabled=checked; rows[2].second.isEnabled=checked
        }
        text("Use pressão absoluta em mbar: 1 bar = 1000 mbar; 1 kPa = 10 mbar. Não presuma 1000 mbar na atmosfera nem tente obter 0 mbar (vácuo total).\n\nAceita vírgula ou ponto. Faixas: 0 a 2,5 V e 0 a 1200 mbar. Escolha duas leituras bem afastadas. A calibração é salva neste aparelho e vale para o painel e o Turbo Virtual.")
        box.addView(Button(activity).apply {
            text="Detalhes da calibração"
            setOnClickListener {
                AlertDialog.Builder(activity).setTitle("Detalhes da calibração")
                    .setMessage("Pressão e tensão devem crescer juntas. Intervalo total mínimo: 0,1 V; entre medições: 0,02 V e 1 mbar.\n\nEntre os pontos é feita interpolação linear. Fora deles, a escala é prolongada e limitada a 0–1200 mbar; a precisão fora da faixa medida não foi validada.\n\nA calibração não altera a tensão recebida, o histórico ou a EEPROM. O painel mantém o mesmo layout e a troca V ↔ mbar pelo toque.")
                    .setPositiveButton("Entendi",null).show()
            }
        })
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
                    if(i==2 && !third.isChecked) return@forEachIndexed
                    val volts=vs.replace(',','.').toDoubleOrNull(); val pressure=ps.replace(',','.').toDoubleOrNull()
                    if(volts==null || pressure==null) { complete=false; v.error="Preencha os volts do TechRace e a pressão do scanner OBD" }
                    else points.add(MapCalibration.Point(volts,pressure))
                }
                if(!complete || !MapCalibration(points.sortedBy { it.volts }).valid()) {
                    toast("Revise as medições: tensão entre 0 e 2,5 V; pressão entre 0 e 1200 mbar. As duas devem aumentar juntas e ter valores diferentes.")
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
