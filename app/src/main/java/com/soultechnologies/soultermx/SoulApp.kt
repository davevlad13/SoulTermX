package com.soultechnologies.soultermx

import android.app.Application

class SoulApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Env.init(this)
        Diag.install()
        com.soultechnologies.soultermx.memory.MindDb.init(this)
        com.soultechnologies.soultermx.radio.RadioMemory.init(this)
        com.soultechnologies.soultermx.control.Control.load()
        com.soultechnologies.soultermx.sleep.Sleep.install(this)
    }
}
