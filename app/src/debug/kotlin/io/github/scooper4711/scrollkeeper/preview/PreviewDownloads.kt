package io.github.scooper4711.scrollkeeper.preview

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadJob
import io.github.scooper4711.scrollkeeper.library.downloads.JobState
import io.github.scooper4711.scrollkeeper.screens.AccountState
import io.github.scooper4711.scrollkeeper.screens.BookOnDevice
import io.github.scooper4711.scrollkeeper.screens.DownloadActions
import io.github.scooper4711.scrollkeeper.screens.LibraryState
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Downloads that fetch nothing: a new one waits, and Retry finishes it. There are no files behind the books. */
internal class PreviewDownloads(private val shown: MutableStateFlow<LibraryState>, private val folder: File) :
    DownloadActions {
    /** The library with a book in each state there is. */
    fun filled(account: AccountState) = LibraryState(
        isLoaded = true,
        titles = SampleTitles.titles(),
        account = account,
        books = mapOf(
            SampleTitles.RULES_PDF to book("Sample Rulebook.pdf"),
            SampleTitles.MAP_PDF to book("Sample Harbor.pdf").copy(isOutdated = true),
            SampleTitles.ERRAND_ZIP to book("Sample Errand.pdf", "Sample Errand Maps.pdf", "Read Me.pdf")
        ),
        jobs = listOf(
            job(SampleTitles.RULES_CHAPTERS, "Sample Rulebook", JobState.InProgress(0.4)),
            job(SampleTitles.WINTER_PDF, "A Winter of Made-Up Weather", JobState.Waiting),
            job(SampleTitles.DECK_PDF, "Sample Condition Cards", JobState.Failed("This is why it failed."))
        ),
        lastUpdateCheck = Instant.parse("2026-12-01T18:30:00Z")
    )

    override fun download(packageID: String) = shown.update { library ->
        val job = job(packageID, nameOf(packageID, library), JobState.Waiting)
        if (library.jobs.any { it.packageID == packageID && it.state.isPending }) library
        else library.copy(jobs = library.jobs.without(packageID) + job)
    }

    override fun retryDownload(packageID: String) = shown.update { library ->
        val name = nameOf(packageID, library)
        library.copy(jobs = library.jobs.without(packageID), books = library.books + (packageID to book("$name.pdf")))
    }

    override fun cancelDownload(packageID: String) = dismissDownload(packageID)

    override fun cancelAllDownloads() = shown.update { library ->
        library.copy(jobs = library.jobs.filterNot { it.state.isPending })
    }

    override fun dismissDownload(packageID: String) = shown.update { it.copy(jobs = it.jobs.without(packageID)) }

    override fun deleteDownload(packageID: String) = shown.update { it.copy(books = it.books - packageID) }

    override fun acknowledgeBooksGoWithApp() = shown.update { it.copy(knowsBooksGoWithApp = true) }

    private fun book(vararg names: String) = BookOnDevice(names.map { File(folder, it) })

    private fun job(packageID: String, name: String, state: JobState) =
        DownloadJob(packageID, titleID = "", name, state)

    private fun nameOf(packageID: String, library: LibraryState): String =
        library.titles.firstOrNull { title -> title.editions.any { it.id == packageID } }?.title.orEmpty()

    private fun List<DownloadJob>.without(packageID: String) = filterNot { it.packageID == packageID }
}
