package io.github.scooper4711.scrollkeeper.device.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import io.github.scooper4711.scrollkeeper.library.downloads.NetworkWatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Whether the device has a network that reaches the internet, as Android sees it for this app. It is what WorkManager
 * means by "connected", so that a run and the job that takes over from it agree.
 */
class DeviceNetwork(context: Context) : NetworkWatch {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    override val isConnected: Boolean
        get() {
            val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

    override suspend fun awaitConnected() = suspendCancellableCoroutine { continuation ->
        val isDone = AtomicBoolean(false)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = resumeOnceConnected()

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                resumeOnceConnected()

            /** Android tells of a network before it has checked it, so each telling asks again. */
            private fun resumeOnceConnected() {
                if (!isConnected || !isDone.compareAndSet(false, true)) return
                connectivity.unregisterNetworkCallback(this)
                continuation.resume(Unit)
            }
        }
        // Tells of the network that is there now too, at once.
        connectivity.registerDefaultNetworkCallback(callback)
        continuation.invokeOnCancellation {
            if (isDone.compareAndSet(false, true)) connectivity.unregisterNetworkCallback(callback)
        }
    }
}
