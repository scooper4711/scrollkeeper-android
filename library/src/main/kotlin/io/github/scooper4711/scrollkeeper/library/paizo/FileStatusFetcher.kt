package io.github.scooper4711.scrollkeeper.library.paizo

import io.github.scooper4711.scrollkeeper.library.models.FileStatus

/** Asks a store whether one edition's file has changed. */
fun interface FileStatusLookup {
    suspend fun fetchFileStatus(packageID: String): FileStatus
}

/** Asks a source about the files of editions, a few at a time. */
class FileStatusFetcher(private val client: FileStatusLookup, private val concurrentLookups: Int) {
    /** Stops at the first failure and returns what it has learned by then. */
    suspend fun fetch(packageIDs: List<String>): List<FileStatus> {
        val learned = mutableListOf<FileStatus>()
        answerOrNull {
            AtOnce(concurrentLookups).forEach(packageIDs, work = { client.fetchFileStatus(it) }) { learned += it }
        }
        return learned
    }
}
