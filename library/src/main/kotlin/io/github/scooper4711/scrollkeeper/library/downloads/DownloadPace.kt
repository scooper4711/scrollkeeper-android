package io.github.scooper4711.scrollkeeper.library.downloads

/** How hard the downloads push: the Apple app's number at a time, and how a run that is cut off tries again. */
object DownloadPace {
    /** At most this many files download at once, to go easy on the stores' servers; the rest wait. */
    const val MAXIMUM_AT_ONCE = 5

    /**
     * How long a run waits for the network before it ends. Android gives a download service about six hours a day,
     * and waiting uses them up.
     */
    const val NETWORK_WAIT_MINUTES = 10L

    /** A run ends after this many tries in a row that brought no new byte, with a network there. */
    const val MAXIMUM_IDLE_TRIES = 5

    /** The pause before the next try; it doubles with each try that brought nothing. */
    const val FIRST_PAUSE_SECONDS = 30L
}

/** How a run ended. A run that Android stops ends with no answer: its coroutine is canceled. */
enum class RunOutcome {
    /** Nothing is left that a run could do: every file is done, canceled or failed. */
    Done,

    /** The network stayed away. The files are interrupted, and a job that waits for a network goes on with them. */
    NetworkAway,

    /**
     * The connection was lost again and again without a new byte. The files stay interrupted until the app is
     * opened or the user resumes them.
     */
    GaveUp
}

/** Counts the tries of one run that brought nothing, and says how long to pause before the next. */
internal class IdleTries {
    private var count = 0
    private var countedLast = false

    val pauseSeconds: Long
        get() = DownloadPace.FIRST_PAUSE_SECONDS shl maxOf(count - 1, 0)

    /** Counts the tries that just ended. True when there have been too many without a new byte. */
    fun ended(gained: Boolean): Boolean {
        countedLast = !gained
        count = if (gained) 0 else count + 1
        return count >= DownloadPace.MAXIMUM_IDLE_TRIES
    }

    /** The network turned out to be away, which Android may say a moment after the connections broke: no try. */
    fun networkWasAway() {
        if (countedLast) count -= 1
        countedLast = false
    }
}
