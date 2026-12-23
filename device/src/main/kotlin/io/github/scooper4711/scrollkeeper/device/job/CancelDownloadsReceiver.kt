package io.github.scooper4711.scrollkeeper.device.job

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The notification's Cancel All: takes every download out of the list that would go on, as the list's own button
 * does. Stopping the job alone would leave them to start again when the app opens.
 */
class CancelDownloadsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val host = context.applicationContext as? DownloadHost ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                host.downloadRunner.cancelAll()
            } finally {
                pending.finish()
            }
        }
    }
}
