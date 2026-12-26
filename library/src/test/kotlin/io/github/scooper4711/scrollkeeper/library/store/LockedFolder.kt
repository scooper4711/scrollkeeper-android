package io.github.scooper4711.scrollkeeper.library.store

import java.io.File
import kotlin.test.assertTrue

/** While `work` runs nothing in this folder can be deleted, nor anything be put in it: the disk itself refuses. */
internal inline fun File.whileLocked(work: () -> Unit) {
    assertTrue(setWritable(false), "can't lock $this")
    try {
        work()
    } finally {
        setWritable(true)
    }
}
