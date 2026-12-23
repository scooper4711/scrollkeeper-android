package io.github.scooper4711.scrollkeeper.device.job

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.scooper4711.scrollkeeper.device.system.DeviceNetwork
import io.github.scooper4711.scrollkeeper.device.system.DeviceRoom
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What only a device can say about the download job: that the merged manifest lets it run as a service for
 * transferring data, and that the parts that ask Android answer. It starts no download and reaches no server.
 */
@RunWith(AndroidJUnit4::class)
class DownloadJobTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun workManagersServiceIsOfTheKindForTransferringData() {
        val service = ComponentName(context, "androidx.work.impl.foreground.SystemForegroundService")
        val info = context.packageManager.getServiceInfo(service, 0)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, info.foregroundServiceType)
    }

    @Test
    fun theManifestAsksForWhatAJobInTheBackgroundNeeds() {
        val asked = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()
        val needed = setOf(
            Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.FOREGROUND_SERVICE, "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
            "android.permission.POST_NOTIFICATIONS"
        )
        assertEquals(needed, needed intersect asked)
    }

    @Test
    fun theNotificationIsOfTheKindTheServiceIs() {
        val job = DownloadJob("pkg", "PZO1E", "Core Rules PDF", JobState.InProgress(0.5))
        val info = DownloadNotification(context, android.R.drawable.stat_sys_download).foregroundInfo(listOf(job))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, info.foregroundServiceType)
        assertEquals("Downloading 1 file", info.notification.extras.getString("android.title"))
    }

    @Test
    fun androidAnswersAboutTheNetworkAndTheRoom() {
        DeviceNetwork(context).isConnected
        assertTrue(DeviceRoom(context).bytesIn(context.filesDir) > 0)
    }
}
