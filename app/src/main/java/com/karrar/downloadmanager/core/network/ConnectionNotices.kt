package com.karrar.downloadmanager.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One-shot connection notices for the app's own toast bar.
 *
 * The network monitor reports *changes*, which covers a drop while the app is
 * running. This channel covers the other order: an action starts while the
 * device is already offline (a shared link arrives, the user presses analyze),
 * so the app can say "no internet" without waiting for a transition.
 */
object ConnectionNotices {

    enum class Kind { OFFLINE, ONLINE }

    data class Event(
        val kind: Kind,
        val at: Long = System.currentTimeMillis(),
    )

    private val _events = MutableStateFlow<Event?>(null)
    val events: StateFlow<Event?> = _events.asStateFlow()

    fun publish(kind: Kind) {
        _events.value = Event(kind)
    }

    fun consume() {
        _events.value = null
    }
}
