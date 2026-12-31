package com.canonly.app.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.canonly.app.MainActivity
import com.canonly.app.R
import com.canonly.app.data.AniListRepository

object CanonlyNotifier {

    const val CHANNEL_NEW_EPISODES = "canonly_new_episodes"
    const val CHANNEL_NEW_SEASONS = "canonly_new_seasons"

    const val EXTRA_ANIME_ID = "extra_anime_id"
    const val EXTRA_ANILIST_ID = "extra_anilist_id"
    const val EXTRA_ANIME_TITLE = "extra_anime_title"
    const val EXTRA_EPISODE_NUMBER = "extra_episode_number"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

    const val ACTION_MARK_WATCHED = "com.canonly.app.notifications.ACTION_MARK_WATCHED"

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** True when an alert would really show: the permission is there and the phone does not block the app. */
    fun canShowAlerts(context: Context): Boolean =
        hasNotificationPermission(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun ensureChannelsCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val episodesChannel = NotificationChannel(
            CHANNEL_NEW_EPISODES,
            "New episodes",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when a new episode of a Watching anime airs in Japan"
        }

        val seasonsChannel = NotificationChannel(
            CHANNEL_NEW_SEASONS,
            "New seasons",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Alerts when a new sequel season is announced for shows in your list"
        }

        manager.createNotificationChannel(episodesChannel)
        manager.createNotificationChannel(seasonsChannel)
    }

    fun episodeNotificationId(anilistId: Int, episodeNumber: Int): Int {
        val raw = ((anilistId * 131) xor (episodeNumber * 17)) and 0x7FFFFFFF
        return raw.coerceAtLeast(1_000)
    }

    fun seasonNotificationId(sequelAnilistId: Int): Int {
        val raw = ((sequelAnilistId * 257) + 50_000) and 0x7FFFFFFF
        return raw.coerceAtLeast(50_000)
    }

    @SuppressLint("MissingPermission")
    fun postEpisodeNotification(
        context: Context,
        anilistId: Int,
        title: String,
        episodeNumber: Int,
        isFillerOrRecap: Boolean,
        skipFillerEnabled: Boolean
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannelsCreated(context)

        val notificationId = episodeNotificationId(anilistId, episodeNumber)
        val copy = NotificationLogic.buildEpisodeNotificationCopy(
            title = title,
            episodeNumber = episodeNumber,
            isFillerOrRecap = isFillerOrRecap,
            skipFillerEnabled = skipFillerEnabled
        )

        val openDetailIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ANIME_ID, AniListRepository.canonicalIdForAniList(anilistId))
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openDetailIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markWatchedIntent = Intent(context, MarkWatchedNotificationReceiver::class.java).apply {
            action = ACTION_MARK_WATCHED
            putExtra(EXTRA_ANILIST_ID, anilistId)
            putExtra(EXTRA_ANIME_TITLE, title)
            putExtra(EXTRA_EPISODE_NUMBER, episodeNumber)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val markWatchedPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 100_000,
            markWatchedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_NEW_EPISODES)
            .setSmallIcon(R.drawable.ic_canonly_notification)
            .setContentTitle(copy.contentTitle)
            .setContentText(copy.contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.contentText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(
                0,
                context.getString(R.string.notification_action_mark_watched),
                markWatchedPendingIntent
            )
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
        return true
    }

    @SuppressLint("MissingPermission")
    fun postNewSeasonNotification(
        context: Context,
        sequelAnilistId: Int,
        title: String
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannelsCreated(context)

        val notificationId = seasonNotificationId(sequelAnilistId)
        val openDetailIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ANIME_ID, AniListRepository.canonicalIdForAniList(sequelAnilistId))
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openDetailIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = "$title: new season announced"
        val notification = NotificationCompat.Builder(context, CHANNEL_NEW_SEASONS)
            .setSmallIcon(R.drawable.ic_canonly_notification)
            .setContentTitle(message)
            .setContentText(context.getString(R.string.notification_new_season_body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
        return true
    }

    fun dismissNotification(context: Context, notificationId: Int) {
        if (notificationId <= 0) return
        NotificationManagerCompat.from(context).cancel(notificationId)
    }
}
