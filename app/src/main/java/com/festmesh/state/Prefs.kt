package com.festmesh.state

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.festmesh.model.Group
import com.festmesh.model.Me
import java.security.SecureRandom

/**
 * Survives app restarts: my identity and my group (so the crew doesn't re-scan the QR).
 * Shared contract. The group key sits in app-private storage, which is fine for the prototype.
 *
 * MainActivity calls init() and loads both into AppState at startup.
 * The Group screen calls saveMe / saveGroup when they change.
 */
object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.applicationContext.getSharedPreferences("festmesh", Context.MODE_PRIVATE)
    }

    /** Random, never 0, created once per install and then reused. Use it when building Me. */
    fun senderId(): Int {
        val existing = sp.getInt(KEY_SENDER_ID, 0)
        if (existing != 0) return existing
        val rng = SecureRandom()
        var id = 0
        while (id == 0) id = rng.nextInt()
        sp.edit().putInt(KEY_SENDER_ID, id).apply()
        return id
    }

    fun saveMe(me: Me) {
        sp.edit()
            .putString(KEY_ME_NAME, me.name)
            .putLong(KEY_ME_COLOR, me.colorArgb)
            .apply()
    }

    /** null = onboarding not finished yet. */
    fun loadMe(): Me? {
        val name = sp.getString(KEY_ME_NAME, null) ?: return null
        return Me(senderId(), name, sp.getLong(KEY_ME_COLOR, 0xFFE91E63))
    }

    fun saveGroup(group: Group?) {
        val e = sp.edit()
        if (group == null) {
            e.remove(KEY_GROUP_ID).remove(KEY_GROUP_NAME).remove(KEY_GROUP_KEY)
        } else {
            e.putString(KEY_GROUP_ID, group.id)
                .putString(KEY_GROUP_NAME, group.name)
                .putString(KEY_GROUP_KEY, Base64.encodeToString(group.key, Base64.NO_WRAP))
        }
        e.apply()
    }

    fun loadGroup(): Group? {
        val id = sp.getString(KEY_GROUP_ID, null) ?: return null
        val name = sp.getString(KEY_GROUP_NAME, null) ?: return null
        val key = sp.getString(KEY_GROUP_KEY, null) ?: return null
        return Group(id, name, Base64.decode(key, Base64.NO_WRAP))
    }

    /** Staff phones only: the staff private key (32 bytes) + staff name. null clears it. */
    fun saveStaff(rawKey: ByteArray?, name: String?) {
        val e = sp.edit()
        if (rawKey == null) {
            e.remove(KEY_STAFF_KEY).remove(KEY_STAFF_NAME)
        } else {
            e.putString(KEY_STAFF_KEY, Base64.encodeToString(rawKey, Base64.NO_WRAP))
                .putString(KEY_STAFF_NAME, name ?: "Staff")
        }
        e.apply()
    }

    fun loadStaff(): Pair<ByteArray, String>? {
        val key = sp.getString(KEY_STAFF_KEY, null) ?: return null
        return Base64.decode(key, Base64.NO_WRAP) to (sp.getString(KEY_STAFF_NAME, null) ?: "Staff")
    }

    private const val KEY_SENDER_ID = "sender_id"
    private const val KEY_ME_NAME = "me_name"
    private const val KEY_ME_COLOR = "me_color"
    private const val KEY_GROUP_ID = "group_id"
    private const val KEY_GROUP_NAME = "group_name"
    private const val KEY_GROUP_KEY = "group_key"
    private const val KEY_STAFF_KEY = "staff_key"
    private const val KEY_STAFF_NAME = "staff_name"
    private const val KEY_ORGANISER_KEY = "organiser_key"

    /** Control-room phone only: the organiser private key (32 bytes). null clears it. */
    fun saveOrganiser(rawKey: ByteArray?) {
        val e = sp.edit()
        if (rawKey == null) e.remove(KEY_ORGANISER_KEY)
        else e.putString(KEY_ORGANISER_KEY, Base64.encodeToString(rawKey, Base64.NO_WRAP))
        e.apply()
    }

    fun loadOrganiser(): ByteArray? = sp.getString(KEY_ORGANISER_KEY, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
}
