package io.github.scooper4711.scrollkeeper.device.job

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadRunner
import io.github.scooper4711.scrollkeeper.library.downloads.RunOutcome
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The download job: calls the app's runner, as a foreground service so that Android lets it go on with the screen
 * off. Everything a download is and does is the runner's; this only keeps the process alive for it.
 *
 * The job never asks WorkManager to try again: that can take minutes while the device dozes. The runner pauses and
 * tries again inside its run, where the service keeps the app awake. When Android stops the job, WorkManager starts
 * it again by itself, and the run goes on from the bytes that are there.
 */
class DownloadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val host: DownloadHost
        get() = checkNotNull(applicationContext as? DownloadHost) { "The Application must implement DownloadHost" }

    private val notification by lazy { DownloadNotification(applicationContext, host.downloadIcon) }

    override suspend fun doWork(): Result {
        val runner = host.downloadRunner
        // A run with nothing to do is over at once, and shows nothing.
        val isShown = runner.hasUnfinished() && goToTheForeground(runner)
        val outcome = try {
            run(runner, isShown)
        } finally {
            notification.clear()
        }
        if (outcome == RunOutcome.NetworkAway) DownloadWork(applicationContext).goOnWhenTheNetworkIsBack()
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        notification.foregroundInfo(host.downloadRunner.jobs.value)

    /**
     * False when Android refuses the service: it does so for work that starts while the app is in the background,
     * and once the day's time for such services is used up. The run goes on then, for as long as a plain job may.
     */
    private suspend fun goToTheForeground(runner: DownloadRunner): Boolean = try {
        setForeground(notification.foregroundInfo(runner.jobs.value))
        true
    } catch (error: IllegalStateException) {
        // A canceled job says so with an exception of this kind too.
        if (error is CancellationException) throw error
        false
    } catch (_: SecurityException) {
        false
    }

    private suspend fun run(runner: DownloadRunner, isShown: Boolean): RunOutcome = coroutineScope {
        val updates = if (isShown) launch { notification.follow(runner.jobs) } else null
        try {
            runner.run()
        } finally {
            updates?.cancel()
        }
    }
}
