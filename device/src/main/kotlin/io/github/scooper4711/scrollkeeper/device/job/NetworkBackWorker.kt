package io.github.scooper4711.scrollkeeper.device.job

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Runs once there is a network again, and asks the runner to go on. It downloads nothing itself: the job that does
 * must not have a network constraint (see `DownloadWork`), so this one carries it.
 */
class NetworkBackWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        // Starts a run only when there is something to go on with and no run is going.
        (applicationContext as? DownloadHost)?.downloadRunner?.resume()
        return Result.success()
    }
}
