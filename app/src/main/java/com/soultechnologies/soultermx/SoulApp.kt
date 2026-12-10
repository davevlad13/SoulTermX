package com.soultechnologies.soultermx

import android.app.Application

class SoulApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Env.init(this)
        // Debian.state starts at Missing in a new process and nothing used to correct it, so a
        // phone with a perfectly good rootfs on disk was told to install it again after every
        // restart. The filesystem is the truth; ask it once, here.
        Debian.refresh()
        Diag.install()
        com.soultechnologies.soultermx.memory.MindDb.init(this)
        com.soultechnologies.soultermx.radio.RadioMemory.init(this)
        com.soultechnologies.soultermx.control.Control.load()
        // Escalation settings are read once here, so the mind can ask "is there a key and a
        // network" without touching disk in the middle of a turn.
        com.soultechnologies.soultermx.mind.Escalate.load()
        com.soultechnologies.soultermx.sleep.Sleep.install(this)
    }
}
