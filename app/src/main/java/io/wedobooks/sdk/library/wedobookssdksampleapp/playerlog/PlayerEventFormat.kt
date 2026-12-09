package io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.wedobooks.sdk.models.Checkout
import io.wedobooks.sdk.models.WdbCastTransfer
import io.wedobooks.sdk.models.WdbCastTransferListener
import io.wedobooks.sdk.models.WdbPlaybackStopReason
import io.wedobooks.sdk.library.wedobookssdksampleapp.utils.formatMinSec

internal fun playbackStateName(state: Int?): String = when (state) {
    null -> "null"
    Player.STATE_IDLE -> "IDLE"
    Player.STATE_BUFFERING -> "BUFFERING"
    Player.STATE_READY -> "READY"
    Player.STATE_ENDED -> "ENDED"
    else -> "UNKNOWN($state)"
}

internal fun formatPosition(positionMs: Long): String = "${formatMinSec(positionMs)} (${positionMs}ms)"

internal fun Checkout?.describe(): String =
    this?.let { "${it.materialId} \"${it.title}\" (checkout ${it.id})" } ?: "null"

internal fun MediaItem?.describe(): String =
    this?.let { "mediaId=${it.mediaId} title=${it.mediaMetadata.title}" } ?: "null"

internal fun WdbPlaybackStopReason?.describe(): String = when (this) {
    null -> "null"
    is WdbPlaybackStopReason.AccessExpired -> "AccessExpired(materialId=$materialId)"
    is WdbPlaybackStopReason.SessionLost ->
        "SessionLost(materialId=$materialId, position=${positionMs?.let(::formatPosition)}, queued=$queuedMaterialIds)"
    else -> toString()
}

internal fun WdbCastTransfer.describe(): String =
    "${if (toCast) "phone -> cast" else "cast -> phone"} book=${checkout?.materialId} " +
        "${mediaItem.describe()} position=${formatPosition(positionMs)} playWhenReady=$playWhenReady"

internal fun castTransferLogger(source: PlayerEventSource) = object : WdbCastTransferListener {
    override fun onCastTransferStarted(transfer: WdbCastTransfer) {
        PlayerEventLog.log(source, "castTransferStarted ${transfer.describe()}")
    }

    override fun onCastTransferCompleted(transfer: WdbCastTransfer) {
        PlayerEventLog.log(source, "castTransferCompleted ${transfer.describe()}")
    }
}
