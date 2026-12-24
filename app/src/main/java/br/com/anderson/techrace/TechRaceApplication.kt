package br.com.anderson.techrace

import android.app.Application

/** The live session belongs to the process/service, never to a dashboard instance. */
class TechRaceApplication : Application() {
    private val holder=lazy { MonitorSession(this) }
    val monitor: MonitorSession get()=holder.value
    override fun onTerminate() {
        if(holder.isInitialized()) monitor.shutdown()
        super.onTerminate()
    }
}
