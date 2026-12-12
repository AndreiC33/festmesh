package com.festmesh.ui.model

import com.festmesh.crypto.GroupCrypto
import com.festmesh.model.Group
import com.festmesh.state.AppState
import com.festmesh.state.Prefs

/**
 * The crew, presented like a friends list. Under the hood it is still ONE shared key per crew
 * (person A's GroupCrypto): scanning someone's code = joining their crew.
 *
 * - You always have a crew: the first time it's needed, a solo crew is created for you, so
 *   "show my code" works straight away (no separate "create group" step).
 * - Joining another crew replaces yours (one crew at a time: the Router checks one key).
 * - Leaving = starting a fresh solo crew with a NEW key. The others keep the old key, so they
 *   can still read each other, but nothing you send from now on.
 */
object Crew {

    sealed interface JoinResult {
        data object NotACrewCode : JoinResult
        data object AlreadyIn : JoinResult
        data class Joined(val group: Group) : JoinResult
    }

    /** My crew, created (solo) if I don't have one yet. Needs onboarding to be done. */
    fun ensure(): Group {
        AppState.group.value?.let { return it }
        val name = AppState.me.value?.name?.let { cleanText("$it's crew", CREW_NAME_MAX_BYTES) } ?: "My crew"
        return GroupCrypto.newGroup(name).also { switchTo(it) }
    }

    /** What the QR code contains. Anyone holding it can join and read the crew. */
    fun qrText(): String = GroupCrypto.toQrString(ensure())

    /** Parses a scanned code. Doesn't join yet: the UI may ask first. */
    fun parse(text: String): Group? = GroupCrypto.fromQrString(text)

    fun isCurrent(g: Group): Boolean {
        val cur = AppState.group.value ?: return false
        return cur.id == g.id && cur.key.contentEquals(g.key)
    }

    fun join(g: Group): JoinResult {
        if (isCurrent(g)) return JoinResult.AlreadyIn
        val safe = Group(g.id, cleanText(g.name, CREW_NAME_MAX_BYTES).ifBlank { "Crew" }, g.key)
        switchTo(safe)
        return JoinResult.Joined(safe)
    }

    /** Leave everyone: a fresh solo crew with a new key. */
    fun leave(): Group {
        val name = AppState.me.value?.name?.let { cleanText("$it's crew", CREW_NAME_MAX_BYTES) } ?: "My crew"
        return GroupCrypto.newGroup(name).also { switchTo(it) }
    }

    /**
     * Saves the crew and clears what belonged to the old one (pins, chat, meet points, answers),
     * so people from the previous crew don't linger on the map as ghosts.
     */
    private fun switchTo(g: Group) {
        Prefs.saveGroup(g)
        AppState.group.value = g
        AppState.friends.value = emptyMap()
        AppState.messages.value = emptyList()
        AppState.meetPoints.value = emptyList()
        AppState.acks.value = emptyMap()
    }

    /** The crew name is shown on other phones' screens: keep it short and clean. */
    const val CREW_NAME_MAX_BYTES = 32
}
