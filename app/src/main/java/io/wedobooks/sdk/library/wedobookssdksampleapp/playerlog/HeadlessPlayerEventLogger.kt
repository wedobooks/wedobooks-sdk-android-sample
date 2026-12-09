package io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog

import io.wedobooks.sdk.WeDoBooksSdk
import io.wedobooks.sdk.models.WdbAudioControllerListener
import io.wedobooks.sdk.models.WdbPlayerUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

private const val ATTACH_ATTEMPTS = 20
private const val ATTACH_RETRY_MS = 500L

object HeadlessPlayerEventLogger {
    private val source = PlayerEventSource.Headless
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false
    private var attachJob: Job? = null
    private var lastUiState = WdbPlayerUiState()

    private val controllerListener = object : WdbAudioControllerListener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            log("controller.onIsPlayingChanged $isPlaying")
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            log("controller.onPlaybackStateChanged ${playbackStateName(playbackState)}")
        }

        override fun onPositionDiscontinuity(oldPositionMs: Long, newPositionMs: Long) {
            log(
                "controller.onPositionDiscontinuity " +
                    "${formatPosition(oldPositionMs)} -> ${formatPosition(newPositionMs)}"
            )
        }
    }

    fun log(message: String) = PlayerEventLog.log(source, message)

    fun start() {
        if (started) return
        started = true
        val player = WeDoBooksSdk.headlessAudioPlayer
        player.setCastTransferListener(castTransferLogger(source))
        player.playerUiState
            .onEach(::logUiStateChanges)
            .catch { log("playerUiState failed: $it") }
            .launchIn(scope)
        player.stopReason
            .drop(1)
            .onEach { log("stopReason ${it.describe()}") }
            .launchIn(scope)
    }

    // The controller is not available until shortly after a load returns.
    fun attachControllerListener() {
        attachJob?.cancel()
        attachJob = scope.launch {
            var failure: Throwable? = null
            repeat(ATTACH_ATTEMPTS) {
                val attached = runCatching {
                    WeDoBooksSdk.headlessAudioPlayer.withAudioController {
                        it.removeListener(controllerListener)
                        it.addListener(controllerListener)
                    }
                }
                if (attached.isSuccess) {
                    log("controller listener attached")
                    return@launch
                }
                failure = attached.exceptionOrNull()
                if (failure is CancellationException) throw failure as CancellationException
                delay(ATTACH_RETRY_MS)
            }
            log("attaching controller listener failed: $failure")
        }
    }

    private fun logUiStateChanges(state: WdbPlayerUiState) {
        val previous = lastUiState
        lastUiState = state
        val changes = buildList {
            if (state.playbackState != previous.playbackState) {
                add("playbackState=${playbackStateName(state.playbackState)}")
            }
            if (state.isPlaying != previous.isPlaying) add("isPlaying=${state.isPlaying}")
            if (state.playWhenReady != previous.playWhenReady) add("playWhenReady=${state.playWhenReady}")
            if (state.playbackSpeed != previous.playbackSpeed) add("speed=${state.playbackSpeed}")
            if (state.sleepTimerSeconds != previous.sleepTimerSeconds) {
                add("sleepTimerSeconds=${state.sleepTimerSeconds}")
            }
            if (state.playerErrorCode != previous.playerErrorCode ||
                state.playerErrorMessage != previous.playerErrorMessage
            ) {
                add("error=${state.playerErrorCode} ${state.playerErrorMessage}")
            }
        }
        if (changes.isNotEmpty()) log("playerUiState ${changes.joinToString()}")
    }
}
