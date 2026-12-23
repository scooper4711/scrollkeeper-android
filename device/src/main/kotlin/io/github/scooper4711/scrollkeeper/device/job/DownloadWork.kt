package io.github.scooper4711.scrollkeeper.device.job

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import io.github.scooper4711.scrollkeeper.library.downloads.RunStarter

/**
 * Starts the download job: one unique piece of WorkManager work, so that two runs never go side by side, and
 * WorkManager brings it back after the app was killed.
 */
class DownloadWork(context: Context) : RunStarter {
    private val context = context.applicationContext

    /**
     * Starts a run now. The runner asks for this only when no run is going, so nothing that is downloading is cut
     * off by the job that takes its place.
     *
     * The job has no network constraint: WorkManager would stop it the moment the network goes, the service would
     * end with it, and Android would freeze the app until someone wakes the phone. The run waits for the network
     * itself.
     */
    override fun startRun() {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(RUN, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * After a run has waited for a network in vain: a small job of its own waits for one, for as long as it takes,
     * and then asks for a run as the app does when it opens. Asking twice leaves one job waiting.
     */
    internal fun goOnWhenTheNetworkIsBack() {
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<NetworkBackWorker>().setConstraints(network).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NETWORK_BACK, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val RUN = "downloads"
        const val NETWORK_BACK = "downloads-network-back"
    }
}
