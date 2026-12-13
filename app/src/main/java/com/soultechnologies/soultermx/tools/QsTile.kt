package com.soultechnologies.soultermx.tools

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Item 31: a Quick Settings tile that turns the DNS logger on and off.
 *
 * If the phone has never granted the VPN consent, the tile opens the app instead of pretending to
 * start something it cannot. The tile state always comes from the service, never from a guess.
 */
class QsTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        paint()
    }

    private fun paint() {
        val t = qsTile ?: return
        t.state = if (DnsVpnService.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "SoulTermX DNS"
        t.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (DnsVpnService.running) {
            DnsVpnService.stop(this)
        } else {
            val prep = android.net.VpnService.prepare(this)
            if (prep != null) {
                // Consent has never been given: open the app rather than fail silently.
                val i = Intent(this, Class.forName("com.soultechnologies.soultermx.MainActivity"))
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivityAndCollapse(i) }
            } else {
                DnsVpnService.start(this)
            }
        }
        paint()
    }
}
