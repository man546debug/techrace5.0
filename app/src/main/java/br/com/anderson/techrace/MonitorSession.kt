package br.com.anderson.techrace

import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/** One serial executor and one transport across every screen and service lifecycle. */
class MonitorSession(private val context: Context) {
    val ioExecutor=Executors.newSingleThreadExecutor()
    private val connectTimer=Executors.newSingleThreadScheduledExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private val prefs=context.getSharedPreferences("techrace_settings",0)
    @Volatile var transport: SerialTransport?=null
    @Volatile var target: ConnectionTarget?=null
    var usbDeviceId: Int?=null
    var lastData: TechRaceLiveData?=null; private set
    var lastSampleAt=0L; private set
    var lastSampleMillis=0L; private set
    var lastRx=byteArrayOf(); private set
    var firmware="Não consultada"
    var status="Aguardando conexão"; private set
    val csvRows=java.util.ArrayDeque<String>()
    val alarms=TelemetryAlarms(context)
    var onIndicator: ((Boolean,Double)->Unit)?=null
    val turbo=TurboVirtual(context) { show,boost -> onIndicator?.invoke(show,boost) }
    var onStatus: ((String)->Unit)?=null
    var onServiceStopped: ((Boolean)->Unit)?=null
    @Volatile var uiOwner=false; private set
    var serviceActive=false; private set
    @Volatile private var epoch=0
    private var closed=false
    private var inFlight=false
    private var failures=0
    private var reconnectAttempts=0
    private val tick=Runnable { step() }
    // Injectable transport factory exercises ownership and reconnect without real hardware in tests.
    internal var openTransport: (ConnectionTarget,()->Boolean)->SerialTransport = ::open

    init { alarms.onPlaybackActive={ turbo.alarm(it) } }
    fun attachUi() {
        uiOwner=true; epoch++; handler.removeCallbacks(tick)
    }
    fun leaveUi() {
        uiOwner=false; epoch++
        if(serviceActive) schedule(0)
    }
    fun serviceStarted() {
        serviceActive=true; turbo.start()
        if(!uiOwner) schedule(0)
    }
    fun serviceEnded(explicit: Boolean) {
        serviceActive=false; epoch++; handler.removeCallbacks(tick)
        if(explicit) prefs.edit().putBoolean("connection_wanted",false).putBoolean("monitor_service_wanted",false).commit()
        alarms.reset(); turbo.failed()
        ioExecutor.execute { closeConnection() }
        if(!uiOwner) turbo.stop()
        onServiceStopped?.invoke(explicit)
    }
    fun opened(t: ConnectionTarget, deviceId: Int?=null) {
        target=t; usbDeviceId=deviceId; failures=0
        status("Conectado • ${if(t.type=="bluetooth") "Bluetooth" else "USB"}")
    }
    fun closeConnection() {
        val old=transport; transport=null; target=null; usbDeviceId=null
        try { old?.close() } catch (_: Exception) {}
    }
    fun record(data: TechRaceLiveData, rx: ByteArray) {
        lastData=data; lastSampleAt=SystemClock.elapsedRealtime(); lastSampleMillis=System.currentTimeMillis(); lastRx=rx.copyOf()
    }
    fun freshData(): TechRaceLiveData? = lastData?.takeIf { SystemClock.elapsedRealtime()-lastSampleAt<4000 }
    fun appendReal(data: TechRaceLiveData) {
        if(csvRows.size>=10000) csvRows.removeFirst()
        csvRows.addLast(listOf(System.currentTimeMillis(),"REAL",firmware.replace(';','_'),
            prefs.getInt("rpm_factor",1).toDouble(),data.rpm,data.injectionMs,data.correctionPercent,
            data.mapVoltage,data.lambdaMv,TechRaceDecoder.temperatureC(data.temperatureRaw) ?: "",
            data.raw6,data.raw4,data.temperatureRaw).joinToString(";"))
    }
    fun shutdown() {
        if(closed) return
        closed=true
        serviceActive=false;epoch++;handler.removeCallbacksAndMessages(null)
        onStatus=null;onIndicator=null;onServiceStopped=null
        alarms.close();turbo.close()
        ioExecutor.execute { closeConnection() };ioExecutor.shutdown();connectTimer.shutdownNow()
    }
    fun usbChanged(detachedId: Int?) {
        if(uiOwner || !serviceActive) return
        if(detachedId!=null && detachedId==usbDeviceId) {
            epoch++;alarms.reset();turbo.failed()
            ioExecutor.execute { closeConnection() }
        }
        schedule(100)
    }
    private fun status(value: String) { status=value; onStatus?.invoke(value) }
    private fun active(token: Int)=serviceActive && !uiOwner && epoch==token
    private fun schedule(delay: Long) {
        handler.removeCallbacks(tick)
        if(serviceActive && !uiOwner) handler.postDelayed(tick,delay)
    }
    private fun savedTarget(): ConnectionTarget? {
        val type=prefs.getString("last_connection_type",null) ?: return null
        if(type!=prefs.getString("connection_type","usb")) return null
        if(type=="bluetooth") {
            val address=prefs.getString("last_bluetooth_address",null) ?: return null
            return ConnectionTarget(type,address=address)
        }
        val vid=prefs.getInt("last_usb_vid",-1);val pid=prefs.getInt("last_usb_pid",-1)
        return if(type=="usb" && vid>=0 && pid>=0) ConnectionTarget(type,vid,pid) else null
    }
    private fun step() {
        if(!serviceActive || uiOwner) return
        if(inFlight) return // completion rechecks ownership and schedules the new owner if needed
        if(prefs.getBoolean("demo_mode",false)) { status("Demonstração pausada em segundo plano"); schedule(2000); return }
        if(!prefs.getBoolean("connection_wanted",false)) { status("Desconectado • abra o painel para conectar"); schedule(2000); return }
        if(transport==null || target==null) {
            if(!prefs.getBoolean("auto_reconnect",true)) { status("Reconexão automática desativada"); schedule(2000); return }
            val wanted=savedTarget()
            if(wanted==null) { status("Abra o painel e selecione o leitor"); schedule(2000); return }
            connect(wanted); return
        }
        if(!prefs.getBoolean("resume_reading",true)) { status("Conectado • leitura pausada"); schedule(1000); return }
        val token=epoch; inFlight=true
        ioExecutor.execute {
            var result: Pair<ByteArray,ByteArray>?=null; var failure: String?=null
            try { result=TelemetryExchange.read(transport ?: error("Porta fechada")) { active(token) } }
            catch (_: CancellationException) {} catch(e: Exception) { failure=e.message ?: "Falha de leitura" }
            val reply=result;val error=failure
            handler.post {
                inFlight=false
                if(!active(token)) { if(serviceActive && !uiOwner) schedule(0); return@post }
                if(reply!=null) {
                    val data=TechRaceDecoder.decode(reply.second,prefs.getInt("rpm_factor",1).toDouble())
                    failures=0;reconnectAttempts=0; record(data,reply.first);appendReal(data)
                    alarms.update(TechRaceDecoder.temperatureC(data.temperatureRaw),data.rpm);turbo.update(data)
                    status("Monitorando • ${if(target?.type=="bluetooth") "Bluetooth" else "USB"}")
                } else if(error!=null) {
                    failures++; alarms.readingFailed();turbo.failed();status("Sem leitura válida • $error")
                    if(failures>=3) { ioExecutor.execute { closeConnection() }; failures=0; alarms.reset() }
                }
                schedule(prefs.getLong("poll_ms",250).coerceIn(80,2000))
            }
        }
    }
    private fun connect(wanted: ConnectionTarget) {
        val token=epoch;inFlight=true;reconnectAttempts++
        status("Aguardando ${if(wanted.type=="bluetooth") "Bluetooth / módulo" else "USB / permissão"}")
        ioExecutor.execute {
            var opened: SerialTransport?=null;var error: String?=null
            try {
                if(!active(token)) throw CancellationException()
                // Dispose of a half-open foreground connection only after its serial work finished.
                closeConnection()
                val candidate=openTransport(wanted) { active(token) }
                if(!active(token)) candidate.close()
                else { opened=candidate;transport=candidate;target=wanted }
            } catch (_: CancellationException) {} catch(e: Exception) { error=e.message ?: "Módulo indisponível" }
            val result=opened;val failure=error
            handler.post {
                inFlight=false
                if(!active(token)) { if(serviceActive && !uiOwner) schedule(0); return@post }
                if(result!=null) { this@MonitorSession.opened(wanted,usbDeviceId);schedule(0) }
                else {
                    status(failure ?: "Aguardando o módulo")
                    schedule(when(reconnectAttempts) { 1->2000;2->5000;3->10000;else->30000 })
                }
            }
        }
    }
    @Suppress("MissingPermission")
    private fun open(t: ConnectionTarget, valid: ()->Boolean): SerialTransport {
        if(t.type=="bluetooth") {
            if(android.os.Build.VERSION.SDK_INT>=31) check(context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==android.content.pm.PackageManager.PERMISSION_GRANTED) { "Abra o painel para autorizar o Bluetooth" }
            val adapter=(context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                ?: error("Bluetooth indisponível")
            check(adapter.isEnabled) { "Ligue o Bluetooth no Android" }
            val device=adapter.getRemoteDevice(t.address)
            check(device.bondState==android.bluetooth.BluetoothDevice.BOND_BONDED) { "Abra o painel para parear o leitor" }
            val socket=device.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))
            val timeout=connectTimer.schedule({ try { socket.close() } catch (_: Exception) {} },12,TimeUnit.SECONDS)
            try { socket.connect();if(!valid()) throw CancellationException();return BluetoothSppTransport(socket) }
            catch(e: Exception) { try { socket.close() } catch (_: Exception) {};throw e }
            finally { timeout.cancel(false) }
        }
        val manager=context.getSystemService(Context.USB_SERVICE) as UsbManager
        val matches=manager.deviceList.values.filter { it.vendorId==t.vendorId && it.productId==t.productId }
        check(matches.size==1) { "Conecte o USB salvo; para escolher outro, abra o painel" }
        val device=matches.single()
        check(manager.hasPermission(device)) { "Abra o TechRace para autorizar o USB" }
        val driver=UsbSerialProber.getDefaultProber().probeDevice(device) ?: error("Conversor não reconhecido")
        val connection=manager.openDevice(device) ?: error("USB indisponível")
        val port=driver.ports.first()
        try {
            port.open(connection);port.setParameters(19200,8,UsbSerialPort.STOPBITS_1,UsbSerialPort.PARITY_NONE)
            if(!valid()) throw CancellationException()
            usbDeviceId=device.deviceId
            return UsbSerialTransport(port)
        } catch(e: Exception) { try { port.close() } catch (_: Exception) {};connection.close();throw e }
    }
}
