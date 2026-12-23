package io.github.scooper4711.scrollkeeper.device.job

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadRunner

/**
 * What the download job needs of the app. The app's `Application` implements it: Android starts the process for the
 * job alone when it goes on with downloads after the app was closed, and then there is no screen to ask.
 */
interface DownloadHost {
    /** The one runner of the process, made without anything a screen brings. */
    val downloadRunner: DownloadRunner

    /** The small icon of the job's notification: a drawable resource. Android's own download arrow by default. */
    val downloadIcon: Int
        get() = android.R.drawable.stat_sys_download
}
