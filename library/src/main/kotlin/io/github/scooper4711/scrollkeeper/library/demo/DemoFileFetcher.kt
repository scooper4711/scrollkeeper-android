package io.github.scooper4711.scrollkeeper.library.demo

import io.github.scooper4711.scrollkeeper.library.downloads.DownloadFailure
import io.github.scooper4711.scrollkeeper.library.downloads.DownloadLink
import io.github.scooper4711.scrollkeeper.library.downloads.FileFetcher
import java.io.File
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * The demo's downloads: every file is the same small PDF, made here, that says it is a sample. It arrives unhurried,
 * so that progress, waiting and canceling can be seen. Nothing is fetched from anywhere.
 */
class DemoFileFetcher(private val duration: Duration = 8.seconds) : FileFetcher {
    override suspend fun fetch(link: DownloadLink, partial: File, onFraction: (Double) -> Unit) {
        if (!link.address.startsWith("https://${DemoLibrary.FILES_HOST}/")) throw DownloadFailure(NOT_IN_DEMO)
        for (step in 1..STEPS) {
            delay(duration / STEPS)
            onFraction(step.toDouble() / STEPS)
        }
        partial.absoluteFile.parentFile?.mkdirs()
        partial.writeBytes(samplePdf)
    }

    @Suppress("kotlin:S899") // What stays goes with the demo's folder when the demo is left.
    override fun discard(partial: File) {
        partial.delete()
    }

    companion object {
        private const val STEPS = 40
        private const val NOT_IN_DEMO = "Downloading the file failed: the demo library has no such file."

        /** A one-page PDF that says what it is. */
        val samplePdf: ByteArray by lazy {
            pdf("Scrollkeeper demo file", "A sample for trying the app, not a real book.")
        }

        private fun pdf(heading: String, line: String): ByteArray {
            val words = "BT /F1 18 Tf 30 120 Td ($heading) Tj /F1 11 Tf 0 -30 Td ($line) Tj ET"
            val objects = listOf(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 200] /Contents 4 0 R " +
                    "/Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length ${words.length} >>\nstream\n$words\nendstream",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
            )
            val text = StringBuilder("%PDF-1.4\n")
            val offsets = objects.mapIndexed { index, body ->
                text.length.also { text.append("${index + 1} 0 obj\n$body\nendobj\n") }
            }
            val table = text.length
            text.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
            offsets.forEach { text.append(String.format(Locale.ROOT, "%010d 00000 n \n", it)) }
            text.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$table\n%%EOF\n")
            return text.toString().toByteArray(Charsets.US_ASCII)
        }
    }
}
