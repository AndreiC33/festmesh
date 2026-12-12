package com.festmesh.ui.model

import com.festmesh.mesh.MeshApi
import com.festmesh.model.ChatMessage
import com.festmesh.state.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Chat messages that never left the phone. MeshApi.sendMessage always adds my message to the
 * chat, even when the mesh isn't running or there's no crew yet, so without this it looks sent.
 *
 * How we tell, without changing the shared MeshApi: every packet the Router actually floods adds 1
 * to meshStats.sent, synchronously on the main thread. If sending a message didn't move the
 * counter, nothing went out. (A message sent with no phones around DOES count as sent: the Router
 * keeps it and passes it on to the next phone that connects.)
 */
object Outbox {
    /** msgId -> why it wasn't sent. */
    val unsent = MutableStateFlow<Map<Long, String>>(emptyMap())

    /** Main thread only (the chat's send button). */
    fun send(text: String) {
        val before = AppState.messages.value.mapTo(HashSet()) { it.msgId }
        val sentBefore = AppState.meshStats.value.sent
        val noCrew = AppState.group.value == null
        MeshApi.sendMessage(text)
        if (AppState.meshStats.value.sent != sentBefore) return
        val added = AppState.messages.value.filter { it.msgId !in before }.map { it.msgId }
        if (added.isEmpty()) return
        val reason = if (noCrew) "no crew yet" else "mesh is off"
        val present = AppState.messages.value.mapTo(HashSet()) { it.msgId }
        unsent.update { map -> map.filterKeys { it in present } + added.associateWith { reason } }
    }

    /** Takes the failed copy out of the chat and sends the text again. */
    fun retry(m: ChatMessage) {
        unsent.update { it - m.msgId }
        AppState.messages.update { list -> list.filterNot { it.msgId == m.msgId } }
        send(m.text)
    }
}
