package io.github.scooper4711.scrollkeeper.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Asks whether the app may show its notification when the first download starts, which is when there is something to
 * show. The answer changes nothing else: a download goes on without it. Asked once each time the app is opened, and
 * Android stops asking by itself after two refusals.
 */
@Composable
internal fun AskForNotifications(isDownloading: Boolean) {
    // Before Android 13 an app needs no permission for it.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    var hasAsked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) {}
    LaunchedEffect(isDownloading) {
        if (!isDownloading || hasAsked || context.has(POST_NOTIFICATIONS)) return@LaunchedEffect
        hasAsked = true
        request.launch(POST_NOTIFICATIONS)
    }
}

private fun Context.has(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
