package com.example.trailmix.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.trailmix.MainActivity

/**
 * Hosts the MediaSession for the app-wide player. Media3 uses it to show
 * the system media controls (notification, lock screen, quick settings)
 * and to keep playback running as a foreground service while music plays,
 * even with the app closed.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        session = MediaSession.Builder(
            this,
            PlaybackController.get(this).sessionPlayer
        )
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo
    ): MediaSession? = session

    /** App swiped away from recents: keep going only if music is playing. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        // The player belongs to PlaybackController and outlives the service.
        session?.release()
        session = null
        super.onDestroy()
    }
}
