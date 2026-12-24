package br.com.anderson.techrace

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.os.Build
import android.provider.Settings
import android.widget.*

class StartupSettings(private val context: Context) {
    private val prefs=context.getSharedPreferences("techrace_settings",0)
    val withAndroid get()=prefs.getBoolean("start_with_android",false)
    val minimized get()=prefs.getBoolean("start_minimized",false)
    fun setWithAndroid(enabled:Boolean)=prefs.edit().putBoolean("start_with_android",enabled).commit()
    fun setMinimized(enabled:Boolean)=prefs.edit().putBoolean("start_minimized",enabled).commit()
    fun show(activity: Activity, afterSave: ()->Unit) {
        val box=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL;setPadding(28,12,28,12) }
        val boot=Switch(activity).apply { text="Iniciar com o Android";isChecked=withAndroid;box.addView(this) }
        val hidden=Switch(activity).apply { text="Iniciar minimizado • em segundo plano";isChecked=minimized;box.addView(this) }
        box.addView(TextView(activity).apply { text="As duas opções ficam salvas neste aparelho.\n\nMinimizado: o monitoramento inicia sem abrir o painel. Toque na notificação TechRace para abrir o aplicativo ou encerrar o monitoramento. Se as notificações estiverem desativadas, o ícone abrirá o painel para você poder configurar o aplicativo. Os alarmes e o Turbo Virtual continuam usando leituras reais.\n\nConecte e autorize o leitor uma primeira vez. A reconexão usa somente o dispositivo salvo e respeita a opção Reconexão automática. Não há gravação automática de ajustes na ECU.\n\nAndroids recentes podem impedir que o painel apareça sozinho ao ligar; nesse caso use a notificação. Algumas multimídias exigem liberar a inicialização automática e retirar a restrição de bateria nas configurações do próprio aparelho. Forçar parada impede a inicialização até você abrir o app novamente." })
        box.addView(Button(activity).apply { text="Configurações do aplicativo no Android";setOnClickListener {
            try { activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:${context.packageName}"))) }
            catch (_: Exception) { Toast.makeText(context,"Abra as configurações do Android e selecione TechRace",Toast.LENGTH_LONG).show() }
        } })
        AlertDialog.Builder(activity).setTitle("Inicialização e segundo plano")
            .setView(ScrollView(activity).apply { addView(box) })
            .setPositiveButton("Salvar") { _,_ ->
                val saved=prefs.edit().putBoolean("start_with_android",boot.isChecked).putBoolean("start_minimized",hidden.isChecked).commit()
                if(saved) { if(boot.isChecked || hidden.isChecked) MonitoringControl.requestNotifications(activity);afterSave() }
                Toast.makeText(context,if(saved) "Preferências de inicialização salvas" else "Não foi possível salvar",Toast.LENGTH_LONG).show()
            }.setNegativeButton("Cancelar",null).show()
    }
}

object MonitoringControl {
    const val SHOW_PANEL="br.com.anderson.techrace.SHOW_PANEL"
    const val CHANNEL="techrace_monitor"
    const val NOTIFICATION=810
    const val PERMISSION_REQUEST=610
    fun session(context:Context)=(context.applicationContext as TechRaceApplication).monitor
    fun channel(context:Context) {
        if(Build.VERSION.SDK_INT>=26) (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(CHANNEL,"Monitoramento TechRace",NotificationManager.IMPORTANCE_LOW).apply {
                description="Conexão com o módulo e monitoramento em segundo plano"
            })
    }
    fun notificationsAvailable(context: Context): Boolean {
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return false
        return (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
    }
    fun canRun(context: Context): Boolean {
        if(Build.VERSION.SDK_INT<34) return true
        if(context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED) return true
        val usb=context.getSystemService(Context.USB_SERVICE) as UsbManager
        return usb.deviceList.values.any { usb.hasPermission(it) }
    }
    fun notification(context: Context, text:String, controls:Boolean=true): Notification {
        channel(context)
        val open=PendingIntent.getActivity(context,810,Intent(context,MainActivity::class.java).apply {
            action=SHOW_PANEL;addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        },PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder=if(Build.VERSION.SDK_INT>=26) Notification.Builder(context,CHANNEL) else Notification.Builder(context)
        builder.setSmallIcon(R.drawable.ic_monitor_notification).setContentTitle("TechRace Flex")
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open)
            .setOngoing(controls).setOnlyAlertOnce(true).setShowWhen(false)
        if(controls) {
            val stop=PendingIntent.getService(context,811,Intent(context,MonitoringService::class.java).setAction(MonitoringService.STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(Notification.Action.Builder(null,"Abrir painel",open).build())
                .addAction(Notification.Action.Builder(null,"Encerrar",stop).build())
        }
        return builder.build()
    }
    fun unavailable(context:Context,message:String) {
        context.getSharedPreferences("techrace_settings",0).edit().putString("monitor_start_error",message).apply()
        try { (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFICATION,notification(context,message,false)) } catch (_: SecurityException) {}
    }
    fun start(context: Context): Boolean {
        if(!canRun(context)) {
            unavailable(context,"Abra o TechRace para autorizar o Bluetooth ou o leitor USB")
            return false
        }
        val prefs=context.getSharedPreferences("techrace_settings",0)
        prefs.edit().putBoolean("monitor_service_wanted",true).remove("monitor_start_error").commit()
        try {
            val intent=Intent(context,MonitoringService::class.java)
            if(Build.VERSION.SDK_INT>=26) context.startForegroundService(intent) else context.startService(intent)
            return true
        } catch (e: Exception) {
            prefs.edit().putBoolean("monitor_service_wanted",false).commit()
            unavailable(context,"Não foi possível iniciar em segundo plano. Abra o painel e confira as permissões do Android.")
            return false
        }
    }
    fun requestNotifications(activity: Activity) {
        if(Build.VERSION.SDK_INT<33 || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) return
        val prefs=activity.getSharedPreferences("techrace_settings",0)
        if(prefs.getBoolean("monitor_notification_asked",false)) return
        prefs.edit().putBoolean("monitor_notification_asked",true).apply()
        activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),PERMISSION_REQUEST)
    }
}
