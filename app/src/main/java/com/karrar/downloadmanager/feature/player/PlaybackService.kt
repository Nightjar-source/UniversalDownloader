package com.karrar.downloadmanager.feature.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.karrar.downloadmanager.MainActivity

/**
 * Owns the single playback [ExoPlayer] and exposes it as a real Android
 * [MediaSession].
 *
 * This is what makes the app use the *system* media player surface instead of a
 * private imitation:
 *
 *  - the notification is the platform media notification (seek bar, position,
 *    duration, play/pause, previous/next, artwork);
 *  - the lock screen, Bluetooth/headset buttons, Android 13+ quick-settings
 *    media controls and Android 14+ media output switcher all drive this
 *    session;
 *  - audio focus, noisy-headset handling and background playback come from
 *    Media3 instead of a hand-rolled foreground service.
 *
 * The UI never creates its own player: [PlayerScreen] connects a
 * `MediaController` to this service, so both the app and the system always show
 * the same position and state.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Nothing is left to play once the task is gone: release the session. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
