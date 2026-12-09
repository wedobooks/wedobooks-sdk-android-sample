package io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog

import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.wedobooks.sdk.models.WdbAudioPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

object WdbAudioPlayerEventLogger {
    private val source = PlayerEventSource.Wdb

    val castTransferListener = castTransferLogger(source)

    fun log(message: String) = PlayerEventLog.log(source, message)

    fun attach(player: WdbAudioPlayer, scope: CoroutineScope) {
        log("player built")
        player.addListener(listener)
        player.stopReason
            .drop(1)
            .onEach { log("stopReason ${it.describe()}") }
            .launchIn(scope)
        player.currentCheckout
            .onEach { log("currentCheckout ${it.describe()}") }
            .launchIn(scope)
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            log("onPlaybackStateChanged ${playbackStateName(playbackState)}")
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            log("onIsPlayingChanged $isPlaying")
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            log("onPlayWhenReadyChanged $playWhenReady reason=${playWhenReadyReason(reason)}")
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            log("onPlaybackSuppressionReasonChanged $playbackSuppressionReason")
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            log("onMediaItemTransition ${mediaItem.describe()} reason=${transitionReason(reason)}")
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            val reasonName = if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                "PLAYLIST_CHANGED"
            } else {
                "SOURCE_UPDATE"
            }
            log("onTimelineChanged items=${timeline.windowCount} reason=$reasonName")
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            log(
                "onPositionDiscontinuity ${formatPosition(oldPosition.positionMs)} -> " +
                    "${formatPosition(newPosition.positionMs)} reason=${discontinuityReason(reason)}"
            )
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            log("onPlaybackParametersChanged speed=${playbackParameters.speed}")
        }

        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
            val type = if (deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) "REMOTE" else "LOCAL"
            log("onDeviceInfoChanged playback=$type")
        }

        override fun onPlayerError(error: PlaybackException) {
            log("onPlayerError ${error.errorCodeName}: ${error.message}")
        }
    }

    private fun playWhenReadyReason(reason: Int) = when (reason) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "USER_REQUEST"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "AUDIO_BECOMING_NOISY"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "END_OF_MEDIA_ITEM"
        Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "SUPPRESSED_TOO_LONG"
        else -> reason.toString()
    }

    private fun transitionReason(reason: Int) = when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
        else -> reason.toString()
    }

    private fun discontinuityReason(reason: Int) = when (reason) {
        Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> "AUTO_TRANSITION"
        Player.DISCONTINUITY_REASON_SEEK -> "SEEK"
        Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> "SEEK_ADJUSTMENT"
        Player.DISCONTINUITY_REASON_SKIP -> "SKIP"
        Player.DISCONTINUITY_REASON_REMOVE -> "REMOVE"
        Player.DISCONTINUITY_REASON_INTERNAL -> "INTERNAL"
        else -> reason.toString()
    }
}
