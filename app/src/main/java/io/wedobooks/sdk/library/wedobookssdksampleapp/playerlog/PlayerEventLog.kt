package io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class PlayerEventSource(val tag: String) {
    Headless("HEADLESS"),
    Wdb("WDB"),
    Sdk("SDK"),
}

data class PlayerEvent(
    val id: Long,
    val timeMs: Long,
    val source: PlayerEventSource,
    val message: String,
)

object PlayerEventLog {
    private const val TAG = "PlayerEvents"
    private const val MAX_EVENTS = 500

    private val nextId = AtomicLong()
    private val _events = MutableStateFlow<List<PlayerEvent>>(emptyList())
    val events: StateFlow<List<PlayerEvent>> = _events.asStateFlow()

    fun log(source: PlayerEventSource, message: String) {
        Log.d(TAG, "[${source.tag}] $message")
        val event = PlayerEvent(nextId.incrementAndGet(), System.currentTimeMillis(), source, message)
        _events.update { (it + event).takeLast(MAX_EVENTS) }
    }

    fun clear() {
        _events.value = emptyList()
    }
}
