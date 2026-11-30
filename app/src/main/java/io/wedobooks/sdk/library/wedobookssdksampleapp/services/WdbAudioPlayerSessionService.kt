package io.wedobooks.sdk.library.wedobookssdksampleapp.services

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.wedobooks.sdk.WeDoBooksSdk
import io.wedobooks.sdk.models.Checkout
import io.wedobooks.sdk.models.CustomCover
import io.wedobooks.sdk.models.WdbAudioPlayer
import io.wedobooks.sdk.models.WdbPlaybackStopReason
import io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog.WdbAudioPlayerEventLogger
import io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog.describe
import io.wedobooks.sdk.library.wedobookssdksampleapp.playerlog.formatPosition
import io.wedobooks.sdk.library.wedobookssdksampleapp.ui.partnerCorrelationId
import io.wedobooks.sdk.library.wedobookssdksampleapp.utils.toCheckout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class WdbAudioPlayerSessionService : MediaLibraryService() {
    private var player: WdbAudioPlayer? = null
    private var session: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    companion object {
        private const val SESSION_ID = "custom_player_session"
        const val LOAD_BOOK_COMMAND = "custom_player.load_book"
        const val RESULT_DID_LOAD = "result_did_load"
        const val RESULT_ERROR_MESSAGE = "result_error_message"
        const val ARG_COVER_URL = "arg_cover_url"
        const val ARG_INITIAL_PROGRESS_MS = "arg_initial_progress_ms"
        const val LOAD_SAMPLE_COMMAND = "custom_player.load_sample"
        const val ARG_SAMPLE_ISBN = "arg_sample_isbn"
        private const val SEEK_INCREMENT_MS = 15_000L
    }

    private val seekButtons = listOf(
        CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15)
            .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .setDisplayName("Back 15 seconds")
            .setSlots(CommandButton.SLOT_BACK)
            .build(),
        CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_15)
            .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            .setDisplayName("Forward 15 seconds")
            .setSlots(CommandButton.SLOT_FORWARD)
            .build(),
    )

    override fun onCreate() {
        super.onCreate()
        attachSession()
    }

    override fun onDestroy() {
        WdbAudioPlayerEventLogger.log("service destroyed, player released")
        serviceScope.cancel()
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return session
    }

    private fun attachSession() {
        val builtPlayer = WeDoBooksSdk.wdbAudioPlayerBuilder()
            .setCoroutineContext(Dispatchers.Main.immediate)
            .enableCast()
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .setCastTransferListener(WdbAudioPlayerEventLogger.castTransferListener)
            .build()
        player = builtPlayer
        WdbAudioPlayerEventLogger.attach(builtPlayer, serviceScope)
        builtPlayer.stopReason
            .onEach { reason ->
                Log.d("WdbAudioPlayerSession", "stopReason= $reason")
                val message = when (reason) {
                    is WdbPlaybackStopReason.AccessExpired ->
                        "Access expired for ${reason.materialId} — playback stopped"
                    is WdbPlaybackStopReason.SessionLost ->
                        "Playing on another device — playback stopped"
                    null -> return@onEach
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
            .launchIn(serviceScope)
        session = MediaLibrarySession.Builder(this, builtPlayer, callback)
            .setId(SESSION_ID)
            .setMediaButtonPreferences(seekButtons)
            .build()
    }

    private suspend fun loadBookInternal(
        checkout: Checkout,
        coverUrl: String?,
        initialProgressMs: Long?,
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        val currentPlayer = player ?: return@withContext false
        // Tear down whatever is currently loaded (e.g. a still-playing sample) before loading the
        // book. loadBook only swaps the media item, so on this reused/shared player the new book
        // would otherwise start on top of the previous item's playback — wrong position and
        // audio/UI desync. The SDK's own AudioServiceManager stops the current content first too.
        currentPlayer.stop()
        val cover = coverUrl?.let { CustomCover.Url(it) }
        // loadBook throws on every failure, so reaching prepare() means it loaded.
        WdbAudioPlayerEventLogger.log(
            "loadBook ${checkout.describe()} initialProgress=${initialProgressMs?.let(::formatPosition)}"
        )
        val mediaItem = currentPlayer.loadBook(
            checkout = checkout,
            cover = cover,
            initialProgressMs = initialProgressMs,
            partnerCorrelationId = partnerCorrelationId,
        )
        WdbAudioPlayerEventLogger.log("loadBook returned ${mediaItem.describe()}")
        currentPlayer.prepare()
        true
    }

    private suspend fun loadSampleInternal(
        isbn: String,
        coverUrl: String?,
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        val currentPlayer = player ?: return@withContext false
        // Tear down whatever is currently loaded before loading the sample, so switching between a
        // book and a sample on this reused/shared player starts cleanly (mirrors loadBookInternal).
        currentPlayer.stop()
        // loadSample plays a progressive MP3 and prepares itself — no extra prepare() needed,
        // and it attaches no stats/progress, so the in-service sample stays a free preview.
        WdbAudioPlayerEventLogger.log("loadSample isbn=$isbn")
        currentPlayer.loadSample(
            isbn = isbn,
            cover = coverUrl?.let { CustomCover.Url(it) },
        )
        WdbAudioPlayerEventLogger.log("loadSample returned")
        true
    }

    private val callback = object : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(SessionCommand(LOAD_BOOK_COMMAND, Bundle.EMPTY))
                .add(SessionCommand(LOAD_SAMPLE_COMMAND, Bundle.EMPTY))
                .build()
            val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
            // The notification shows previous/next in the back/forward slots while those
            // commands are available, which leaves no room for the 15 second buttons.
            if (session.isMediaNotificationController(controller)) {
                result.setAvailablePlayerCommands(
                    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                        .removeAll(
                            Player.COMMAND_SEEK_TO_PREVIOUS,
                            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                            Player.COMMAND_SEEK_TO_NEXT,
                            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        )
                        .build()
                )
            }
            return result.build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == LOAD_SAMPLE_COMMAND) {
                val resultFuture = SettableFuture.create<SessionResult>()
                val isbn = args.getString(ARG_SAMPLE_ISBN)
                if (isbn.isNullOrBlank()) {
                    resultFuture.set(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                    return resultFuture
                }
                val coverUrl = args.getString(ARG_COVER_URL)
                serviceScope.launch {
                    val outcome = runCatching {
                        loadSampleInternal(isbn = isbn, coverUrl = coverUrl)
                    }
                    outcome.exceptionOrNull()?.let {
                        if (it is CancellationException) throw it
                        WdbAudioPlayerEventLogger.log("loadSample failed: $it")
                    }
                    val loaded = outcome.getOrDefault(false)
                    val extras = Bundle().apply {
                        putBoolean(RESULT_DID_LOAD, loaded)
                        outcome.exceptionOrNull()?.let { putString(RESULT_ERROR_MESSAGE, it.message) }
                    }
                    resultFuture.set(
                        SessionResult(
                            if (loaded) SessionResult.RESULT_SUCCESS else SessionResult.RESULT_ERROR_UNKNOWN,
                            extras
                        )
                    )
                }
                return resultFuture
            }
            if (customCommand.customAction != LOAD_BOOK_COMMAND) {
                return super.onCustomCommand(session, controller, customCommand, args)
            }
            val resultFuture = SettableFuture.create<SessionResult>()
            val checkout = args.toCheckout()
            if (checkout == null) {
                resultFuture.set(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                return resultFuture
            }
            val coverUrl = args.getString(ARG_COVER_URL)
            val initialProgressMs = args.getLong(ARG_INITIAL_PROGRESS_MS, -1L)
                .takeIf { it >= 0L }

            serviceScope.launch {
                val outcome = runCatching {
                    loadBookInternal(
                        checkout = checkout,
                        coverUrl = coverUrl,
                        initialProgressMs = initialProgressMs
                    )
                }
                outcome.exceptionOrNull()?.let {
                    if (it is CancellationException) throw it
                    WdbAudioPlayerEventLogger.log("loadBook failed: $it")
                }
                val loaded = outcome.getOrDefault(false)
                // loadBook throws on every failure — hand the reason back to the screen.
                val extras = Bundle().apply {
                    putBoolean(RESULT_DID_LOAD, loaded)
                    outcome.exceptionOrNull()?.let { putString(RESULT_ERROR_MESSAGE, it.message) }
                }
                resultFuture.set(
                    SessionResult(
                        if (loaded) SessionResult.RESULT_SUCCESS else SessionResult.RESULT_ERROR_UNKNOWN,
                        extras
                    )
                )
            }
            return resultFuture
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId("custom_root")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("WdbAudioPlayer")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }
    }
}
