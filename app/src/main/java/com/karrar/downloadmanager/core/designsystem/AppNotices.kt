package com.karrar.downloadmanager.core.designsystem

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Global in-app notice shown by [AppRoot] above every screen/sheet. */
object AppNotices {
    data class Notice(
        val message: String,
        val kind: NoticeKind = NoticeKind.INFO,
        val actionLabel: String? = null,
        val actionUrl: String? = null,
        val id: Long = System.currentTimeMillis(),
    )

    private val _current = MutableStateFlow<Notice?>(null)
    val current: StateFlow<Notice?> = _current.asStateFlow()

    /** True while a full-screen sheet hosts the notice in its own window. */
    private val _sheetHost = MutableStateFlow(false)
    val sheetHost: StateFlow<Boolean> = _sheetHost.asStateFlow()

    fun setSheetHost(active: Boolean) {
        _sheetHost.value = active
    }

    fun show(
        message: String,
        kind: NoticeKind = NoticeKind.INFO,
        actionLabel: String? = null,
        actionUrl: String? = null,
    ) {
        if (message.isBlank()) return
        _current.value = Notice(
            message = message,
            kind = kind,
            actionLabel = actionLabel,
            actionUrl = actionUrl,
        )
    }

    fun consume() {
        _current.value = null
    }
}
