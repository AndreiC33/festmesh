package com.festmesh.notify

import android.content.Context
import com.festmesh.model.Friend

/**
 * Local notifications (no internet needed): "Ana is here · left of the sound desk · 3 hops · 1 min ago".
 *
 * TODO (app):
 *  - collect AppState.events and call the show* functions below
 *  - high-importance NotificationChannel so it shows as a pop-up
 *  - tap opens MainActivity centred on the friend's pin
 *  - one notification per packet (Router's seen-cache already guarantees this)
 */
class Notifier(private val context: Context) {

    fun showHere(friend: Friend) {
        // TODO
    }

    fun showMeetPoint(fromName: String, label: String) {
        // TODO
    }

    fun showSos(fromName: String) {
        // TODO
    }
}
