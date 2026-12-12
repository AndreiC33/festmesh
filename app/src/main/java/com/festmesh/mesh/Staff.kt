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

    /**
     * Staff side, for the organiser dashboard (/state): per SOS id, unix seconds of the first send
     * (sender's clock), of when this phone first got it, and of the first "on my way" seen from
     * any staff phone.
     */
    val sentAt = LinkedHashMap<Long, Long>()
    val receivedAt = LinkedHashMap<Long, Long>()
    val comingAt = LinkedHashMap<Long, Long>()

    fun noteComing(id: Long) {
        if (id !in comingAt) comingAt[id] = System.currentTimeMillis() / 1000
        while (comingAt.size > KEEP_MAX) comingAt.remove(comingAt.keys.first())
    }

    /** Staff side: SOS I tapped "coming" on (re-sends of those get COMING, not DELIVERED). */
    val answered = mutableSetOf<Long>()

    /** Called at startup (MainActivity / Mesh.start). Safe to call more than once. */
    fun loadSaved() {
        Offers.loadSaved()
        if (privateKey != null) return
        val saved = Prefs.loadStaff() ?: return
        privateKey = try { StaffCrypto.privateKeyFromRaw(saved.first) } catch (e: Exception) { null }
        if (privateKey == null) return
        name = saved.second
        AppState.staffMode.value = true
    }

    /** A staff QR (k = staff key), or the control-room QR (k + o = organiser key, can send offers). */
    fun join(qrText: String): Boolean {
        val staff = StaffCrypto.fromQrString(qrText)
        val organiser = com.festmesh.crypto.OrganiserCrypto.fromQrString(qrText)
        if (staff == null && organiser == null) return false
        if (staff != null) {
            val (key, staffName) = staff
            privateKey = key
            name = staffName
            Prefs.saveStaff(StaffCrypto.rawOf(key), staffName)
            AppState.staffMode.value = true
            MeshLog.add("staff mode ON as $staffName")
        }
        if (organiser != null) {
            Offers.setKey(organiser)
            MeshLog.add("control room: this phone can send festival offers")
        }
        return true
    }

    fun leave() {
        privateKey = null
        received.clear()
        answered.clear()
        Prefs.saveStaff(null, null)
        Offers.setKey(null)
        AppState.staffMode.value = false
        AppState.sosAlerts.value = emptyList()
        MeshLog.add("staff mode OFF")
    }

    fun rememberOutgoing(msgId: Long, out: StaffCrypto.Outgoing) {
        outgoing[msgId] = out
        while (outgoing.size > KEEP_MAX) outgoing.remove(outgoing.keys.first())
    }

    fun rememberReceived(msgId: Long, keys: StaffCrypto.SosKeys, sentAtS: Long) {
        received[msgId] = keys
        if (msgId !in receivedAt) receivedAt[msgId] = System.currentTimeMillis() / 1000
        if (msgId !in sentAt || sentAtS < sentAt[msgId]!!) sentAt[msgId] = sentAtS
        for (m in listOf(received, receivedAt, sentAt)) while (m.size > KEEP_MAX) m.remove(m.keys.first())
    }

    private const val KEEP_MAX = 200
}
