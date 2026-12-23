package io.github.scooper4711.scrollkeeper.device.job

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import androidx.work.ForegroundInfo
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadNotice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The notification of the download job: how many files, how far, and Cancel All. Its words are `DownloadNotice`'s.
 * Without the permission to show notifications Android keeps it out of the drawer, and the job runs all the same.
 */
internal class DownloadNotification(private val context: Context, private val icon: Int) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** What WorkManager needs to run the job as a foreground service of the kind for transferring data. */
    fun foregroundInfo(jobs: List<DownloadJob>): ForegroundInfo {
        val channel = NotificationChannel(CHANNEL, DownloadNotice.CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        return ForegroundInfo(ID, build(DownloadNotice.of(jobs)), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    /** Keeps the notification up to date until it is canceled, at most once a second: Android drops more. */
    suspend fun follow(jobs: Flow<List<DownloadJob>>) {
        jobs.map(DownloadNotice::of).distinctUntilChanged().conflate().collect { notice ->
            manager.notify(ID, build(notice))
            delay(UPDATE_PAUSE_MILLIS)
        }
    }

    /** Takes the notification away, in case Android never let the service start that would take it along. */
    fun clear() = manager.cancel(ID)

    private fun build(notice: DownloadNotice): Notification {
        val cancelIcon = Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel)
        val cancel = Notification.Action.Builder(cancelIcon, DownloadNotice.CANCEL_ALL, cancelAll()).build()
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(icon)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setProgress(WHOLE, notice.percent, !notice.showsProgress)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(cancel)
            .build()
    }

    private fun cancelAll(): PendingIntent =
        PendingIntent.getBroadcast(context, 0, Intent(context, CancelDownloadsReceiver::class.java), FLAGS)

    /** Tapping the notification opens the app, where the downloads list is. Null for an app without a screen. */
    private fun openApp(): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, FLAGS) }

    private companion object {
        const val CHANNEL = "downloads"
        const val ID = 1
        const val WHOLE = 100
        const val UPDATE_PAUSE_MILLIS = 1000L
        const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
