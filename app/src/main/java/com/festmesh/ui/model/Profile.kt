package com.festmesh.ui.model

import android.content.Context
import com.festmesh.model.Me
import com.festmesh.notify.Notifier
import com.festmesh.state.AppState
import com.festmesh.state.Prefs

/**
 * The name travels inside EVERY encrypted packet (PacketBody.senderName), so it's kept short:
 * small packets relay faster and cost less battery. Limit is in UTF-8 bytes, not characters,
 * because Romanian letters like ă, ș, ț take 2 bytes each.
 */
const val NAME_MAX_BYTES = 20

/** "I'm here" note limit, from the packet format (PacketBody.text for HERE: max 60 B). */
const val HERE_NOTE_MAX_BYTES = 60

/**
 * Cleans what the user typed: no control characters or line breaks (the name shows up in
 * notifications and on other people's maps), single spaces, and at most [NAME_MAX_BYTES] bytes.
 * Never cuts a character in half.
 */
fun cleanName(raw: String): String = cleanText(raw, NAME_MAX_BYTES)

/** Same cleaning for any short text that goes into a packet (names, notes, meet labels). */
fun cleanText(raw: String, maxBytes: Int): String {
    val noControl = raw.filterNot { it.isISOControl() }.replace(Regex("\\s+"), " ").trimStart()
    val out = StringBuilder()
    var bytes = 0
    var i = 0
    while (i < noControl.length) {
        val cp = noControl.codePointAt(i)
        val chunk = String(Character.toChars(cp))
        val size = chunk.toByteArray(Charsets.UTF_8).size
        if (bytes + size > maxBytes) break
        out.append(chunk)
        bytes += size
        i += Character.charCount(cp)
    }
    return out.toString()
}

fun nameBytes(name: String): Int = name.toByteArray(Charsets.UTF_8).size

/**
 * Bridges the UI and saved settings.
 *
 * MainActivity (person A) is meant to call Prefs.init and load these at startup. Until that's
 * in, the UI does it here too. Running it twice is harmless: init just re-opens the same file,
 * and the loads only fill AppState when it's still empty.
 */
object Session {
    fun load(context: Context) {
        Prefs.init(context)
        Notifier.start(context) // once per process: keeps showing mesh notifications with the screen off
        Crowds.start()          // crowd history per place, for the place card
        if (AppState.me.value == null) AppState.me.value = Prefs.loadMe()
        if (AppState.group.value == null) AppState.group.value = Prefs.loadGroup()
    }

    /** End of onboarding: build my identity (senderId comes from Prefs, created once per install). */
    fun finishOnboarding(name: String, colorArgb: Long) {
        val me = Me(senderId = Prefs.senderId(), name = name.trim(), colorArgb = colorArgb)
        Prefs.saveMe(me)
        AppState.me.value = me
    }
}
