package br.com.anderson.techrace

import android.os.SystemClock
import java.util.concurrent.CancellationException

/** Read-only service transaction using the same framing and timeouts as the dashboard. */
object TelemetryExchange {
    fun read(port: SerialTransport, valid: () -> Boolean): Pair<ByteArray, ByteArray> {
        fun checkActive() { if(!valid()) throw CancellationException() }
        checkActive()
        val buffer=ByteArray(128)
        val drainDeadline=SystemClock.elapsedRealtime()+350
        while(port.read(buffer,40)>0) {
            checkActive()
            check(SystemClock.elapsedRealtime()<drainDeadline) { "Serial sem intervalo ocioso" }
        }
        checkActive()
        port.write(TechRaceProtocol.READ_LIVE_10,500)
        val reply=LiveResponseBuffer()
        val deadline=SystemClock.elapsedRealtime()+1400
        while(SystemClock.elapsedRealtime()<deadline) {
            checkActive()
            val n=port.read(buffer,60)
            if(n>0) { reply.append(buffer.copyOf(n)); if(reply.snapshot().size>=13) break }
        }
        checkActive()
        val rx=reply.snapshot()
        check(rx.size==13) { "Resposta com ${rx.size} bytes; esperado: 13" }
        return rx to (reply.payload() ?: error("CRC inválido"))
    }
}
