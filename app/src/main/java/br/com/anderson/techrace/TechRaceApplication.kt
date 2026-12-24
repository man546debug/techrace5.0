package br.com.anderson.techrace

import android.app.Application

/** The live session belongs to the process/service, never to a dashboard instance. */
class TechRaceApplication : Application() {
    val monitor: MonitorSession by lazy { MonitorSession(this) }
}
