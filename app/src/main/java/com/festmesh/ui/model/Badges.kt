package com.festmesh.ui.model

import kotlinx.coroutines.flow.MutableStateFlow

/** Small counters for the tab bar. Unread chat messages: set by the Notifier, cleared by the Chat tab. */
object Badges {
    val unreadChat = MutableStateFlow(0)
}
