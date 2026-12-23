package io.github.scooper4711.scrollkeeper.library.paizo

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Does a list of work with at most `limit` pieces under way. */
internal class AtOnce(private val limit: Int) {
    /**
     * Gives each item's result to `use`, one after another, as they finish. The next piece starts once a result has
     * been used. The first failure stops the pieces still under way and is thrown.
     */
    suspend fun <Item, Answer> forEach(
        items: List<Item>,
        work: suspend (Item) -> Answer,
        use: suspend (Answer) -> Unit
    ) = coroutineScope {
        val waiting = items.iterator()
        val finished = Channel<Result<Answer>>(Channel.UNLIMITED)
        fun startNext() {
            if (!waiting.hasNext()) return
            val item = waiting.next()
            launch { finished.send(runCatching { work(item) }) }
        }
        repeat(limit.coerceAtLeast(1)) { startNext() }
        repeat(items.size) {
            use(finished.receive().getOrThrow())
            startNext()
        }
    }
}
