package com.devqissy.backapp.util

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Bridge between the install BroadcastReceiver and the ViewModel.
 *
 * The install result can be surfaced by two places: the receiver itself (when
 * no UI is alive) and the ViewModel. To avoid showing the same outcome twice,
 * the receiver only toasts when [hasActiveCollector] is false.
 */
object InstallEventBus {

    sealed class InstallEvent {
        abstract val key: String

        // -1 when the system didn't hand us a session id.
        abstract val sessionId: Int

        data class Success(
            override val key: String,
            override val sessionId: Int
        ) : InstallEvent()

        data class Error(
            override val key: String,
            override val sessionId: Int,
            val message: String
        ) : InstallEvent()

        data class PendingUserAction(
            override val key: String,
            override val sessionId: Int
        ) : InstallEvent()

        // User-initiated cancellation — not an error, reported once.
        data class Cancelled(
            override val key: String,
            override val sessionId: Int
        ) : InstallEvent()
    }

    private val _events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 32)
    val events = _events.asSharedFlow()

    // Callable from a BroadcastReceiver, which has no MainScope.
    fun emit(event: InstallEvent) {
        _events.tryEmit(event)
    }

    /**
     * True while a live ViewModel is collecting and will surface the event
     * itself, in which case the receiver must not toast again.
     *
     * Read straight off the SharedFlow so there's no manual counter or
     * race between registering a listener and starting to collect.
     */
    val hasActiveCollector: Boolean
        get() = _events.subscriptionCount.value > 0
}