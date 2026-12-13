package com.karrar.downloadmanager.core.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One in-app "download finished" event for the active window.
 *
 * A finished download used to be announced only by a system notification and a
 * fleeting toast. The app now shows a proper dialog with two real choices
 * (watch the downloads / open the app) and a "not now" dismissal, so the user
 * decides what happens next instead of losing the moment.
 */
object DownloadCompletions {

    data class Notice(
        val id: Long,
        val title: String,
    )

    private val _current = MutableStateFlow<Notice?>(null)
    val current: StateFlow<Notice?> = _current.asStateFlow()

    fun publish(id: Long, title: String) {
        _current.value = Notice(id, title)
    }

    fun consume() {
        _current.value = null
    }
}
