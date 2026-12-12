package com.festmesh.mesh

import com.festmesh.crypto.StaffCrypto
import com.festmesh.state.AppState
import com.festmesh.state.Prefs
import java.security.PrivateKey

/**
 * Staff mode + SOS key bookkeeping (main thread only). Owned by person A.
 * The private key is kept in app-private Prefs so a staff phone stays staff after a restart.
 */
object Staff {
    var privateKey: PrivateKey? = null
        private set
    var name: String = "Staff"
        private set

    /** Sender side: first msgId of each of my SOS -> its one-time keys (re-sends reuse them). */
    val outgoing = LinkedHashMap<Long, StaffCrypto.Outgoing>()

    /** Staff side: SOS msgId -> keys from opening it (to send and read receipts). */
    val received = LinkedHashMap<Long, StaffCrypto.SosKeys>()

    /** Staff side: SOS I tapped "coming" on (re-sends of those get COMING, not DELIVERED). */
    val answered = mutableSetOf<Long>()

    /** Called at startup (MainActivity / Mesh.start). Safe to call more than once. */
    fun loadSaved() {
        if (privateKey != null) return
        val saved = Prefs.loadStaff() ?: return
        privateKey = try { StaffCrypto.privateKeyFromRaw(saved.first) } catch (e: Exception) { null }
        if (privateKey == null) return
        name = saved.second
        AppState.staffMode.value = true
    }

    fun join(qrText: String): Boolean {
        val (key, staffName) = StaffCrypto.fromQrString(qrText) ?: return false
        privateKey = key
        name = staffName
        Prefs.saveStaff(StaffCrypto.rawOf(key), staffName)
        AppState.staffMode.value = true
        MeshLog.add("staff mode ON as $staffName")
        return true
    }

    fun leave() {
        privateKey = null
        received.clear()
        answered.clear()
        Prefs.saveStaff(null, null)
        AppState.staffMode.value = false
        AppState.sosAlerts.value = emptyList()
        MeshLog.add("staff mode OFF")
    }

    fun rememberOutgoing(msgId: Long, out: StaffCrypto.Outgoing) {
        outgoing[msgId] = out
        while (outgoing.size > KEEP_MAX) outgoing.remove(outgoing.keys.first())
    }

    fun rememberReceived(msgId: Long, keys: StaffCrypto.SosKeys) {
        received[msgId] = keys
        while (received.size > KEEP_MAX) received.remove(received.keys.first())
    }

    private const val KEEP_MAX = 200
}
