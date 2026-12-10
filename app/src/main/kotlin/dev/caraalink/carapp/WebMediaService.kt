package dev.caraalink.carapp

import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.service.media.MediaBrowserService
import dev.caraalink.web.WebLauncherBus
import dev.caraalink.web.WebTarget

/**
 * A media browser with nothing to play.
 *
 * Android Auto builds its media list from `MediaBrowserService` components and shows each
 * service's own `android:label`, not the app's -- so one APK can offer several tiles. The
 * single item here is not a track: choosing it asks the live head-unit session to open its
 * split pane with [target].
 *
 * The MediaSession exists only so the transport callbacks fire. Android Auto controls a media
 * app through the session, and without one the tile is listed but does nothing when tapped.
 */
abstract class WebMediaService : MediaBrowserService() {

    protected abstract val target: WebTarget

    private lateinit var session: MediaSession

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "aabridge-${target.name.lowercase()}").apply {
            setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
            )
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = openSplit()
                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = openSplit()
                override fun onPause() = WebLauncherBus.requestClose()
                override fun onStop() = WebLauncherBus.requestClose()
            })
            isActive = true
        }
        sessionToken = session.sessionToken
        publish(PlaybackState.STATE_NONE)
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?,
    ): BrowserRoot = BrowserRoot(ROOT_ID, null)

    /**
     * Android Auto subscribes to the root when the driver actually opens the app -- enumerating
     * the list only binds it and asks for the root. Opening here means the split is already on
     * screen, instead of showing a one-item list that needs a second tap.
     */
    override fun onSubscribe(parentId: String, subscribers: MediaBrowserService.SubscribeCallback) {
        super.onSubscribe(parentId, subscribers)
        if (parentId == ROOT_ID) openSplit()
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowser.MediaItem>>,
    ) {
        if (parentId != ROOT_ID) {
            result.sendResult(mutableListOf())
            return
        }
        val description = MediaDescription.Builder()
            .setMediaId(ITEM_ID)
            .setTitle("${target.title} (split)")
            .setSubtitle("Buka di panel kanan head unit")
            .build()
        result.sendResult(
            mutableListOf(MediaBrowser.MediaItem(description, MediaBrowser.MediaItem.FLAG_PLAYABLE)),
        )
    }

    private fun openSplit() {
        WebLauncherBus.request(target)
        publish(PlaybackState.STATE_PLAYING)
    }

    private fun publish(state: Int) {
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, target.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "AA Bridge")
                .build(),
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_STOP or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID,
                )
                .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build(),
        )
    }

    override fun onDestroy() {
        runCatching { session.release() }
        super.onDestroy()
    }

    companion object {
        private const val ROOT_ID = "aabridge_web_root"
        private const val ITEM_ID = "aabridge_web_open"
    }
}

/** Android Auto tile "YouTube": a split with m.youtube.com on the right. */
class YoutubeMediaService : WebMediaService() {
    override val target: WebTarget = WebTarget.YOUTUBE
}

/** Android Auto tile "TV Live ID": a split with the local channel list on the right. */
class TvMediaService : WebMediaService() {
    override val target: WebTarget = WebTarget.TV
}
