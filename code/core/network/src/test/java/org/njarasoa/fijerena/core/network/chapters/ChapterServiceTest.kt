package org.njarasoa.fijerena.core.network.chapters

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.njarasoa.fijerena.core.network.chapters.EbmlBuilder.Title
import org.njarasoa.fijerena.core.player.domain.ChapterMark
import java.io.File
import java.io.IOException

class ChapterServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file =
        EbmlBuilder.file(
            EbmlBuilder.chapters(EbmlBuilder.edition(EbmlBuilder.atom(0, Title("One")), EbmlBuilder.atom(5_000, Title("Two")))),
        )
    private val expected = listOf(ChapterMark("One", 0), ChapterMark("Two", 5_000))

    private class Counting(
        private val inner: MemoryBytes,
        private val delayMs: Long = 0,
        private val fail: Boolean = false,
    ) : RandomAccessBytes {
        override val size get() = inner.size

        override fun read(
            offset: Long,
            length: Int,
        ): ByteArray {
            if (delayMs > 0) Thread.sleep(delayMs)
            if (fail) throw IOException("link down")
            return inner.read(offset, length)
        }
    }

    private fun service(
        cacheFile: File? = null,
        foregroundMs: Long = 2_000,
    ) = ChapterService(cacheFile, Dispatchers.IO, foregroundMs = foregroundMs, backgroundMs = 5_000)

    private fun source(
        memory: MemoryBytes,
        modified: Long = 10L,
        delayMs: Long = 0,
        fail: Boolean = false,
        closed: BooleanArray = BooleanArray(1),
    ) = ChapterSource(Counting(memory, delayMs, fail), modified) { closed[0] = true }

    @Test
    fun `a supported file gives its chapters and the handle is closed`() =
        runBlocking {
            val closed = BooleanArray(1)
            val result = service().chaptersFor(1L, "a/b.mkv", "b.mkv") { source(MemoryBytes(file), closed = closed) }
            assertEquals(expected, result)
            assertTrue(closed[0])
        }

    @Test
    fun `an unsupported extension is not opened`() =
        runBlocking {
            var opened = false
            val result =
                service().chaptersFor(1L, "a/b.avi", "b.avi") {
                    opened = true
                    null
                }
            assertTrue(result.isEmpty())
            assertFalse(opened)
        }

    @Test
    fun `the second play is served from the cache without reading the file`() =
        runBlocking {
            val memory = MemoryBytes(file)
            val service = service()
            assertEquals(expected, service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory) })
            val readsAfterFirst = memory.readCount
            assertEquals(expected, service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory) })
            assertEquals(readsAfterFirst, memory.readCount)
        }

    @Test
    fun `a changed file or time is read again`() =
        runBlocking {
            val memory = MemoryBytes(file)
            val service = service()
            service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory, modified = 1) }
            val reads = memory.readCount
            service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory, modified = 2) }
            assertTrue(memory.readCount > reads)
        }

    @Test
    fun `an empty result is cached too`() =
        runBlocking {
            val memory = MemoryBytes(EbmlBuilder.file(EbmlBuilder.cluster(10), withSeek = false))
            val service = service()
            assertTrue(service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory) }.isEmpty())
            val reads = memory.readCount
            assertTrue(reads > 0)
            assertTrue(service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory) }.isEmpty())
            assertEquals(reads, memory.readCount)
        }

    @Test
    fun `a read error is not cached so the next play tries again`() =
        runBlocking {
            val service = service()
            assertTrue(service.chaptersFor(1L, "x.mkv", "x.mkv") { source(MemoryBytes(file), fail = true) }.isEmpty())
            assertEquals(expected, service.chaptersFor(1L, "x.mkv", "x.mkv") { source(MemoryBytes(file)) })
        }

    @Test
    fun `a file that cannot be opened gives no chapters`() =
        runBlocking {
            assertTrue(service().chaptersFor(1L, "x.mkv", "x.mkv") { null }.isEmpty())
            assertTrue(service().chaptersFor(1L, "x.mkv", "x.mkv") { throw IOException("gone") }.isEmpty())
        }

    @Test
    fun `a slow read returns nothing now and fills the cache for the next play`() =
        runBlocking {
            val memory = MemoryBytes(file)
            val service = service(foregroundMs = 100)
            val started = System.nanoTime()
            val first = service.chaptersFor(1L, "x.mkv", "x.mkv") { source(memory, delayMs = 150) }
            val waitedMs = (System.nanoTime() - started) / 1_000_000
            assertTrue(first.isEmpty())
            assertTrue("waited $waitedMs ms", waitedMs < 140)
            // The background read finishes on its own.
            delay(1_000)
            assertEquals(expected, service.chaptersFor(1L, "x.mkv", "x.mkv") { source(MemoryBytes(file)) })
        }

    @Test
    fun `the cache file survives a new service and holds no path`() =
        runBlocking {
            val cacheFile = File(folder.root, "chapters_1.json")
            service(cacheFile).chaptersFor(1L, "Private Folder/Secret Name.mkv", "Secret Name.mkv") { source(MemoryBytes(file)) }
            val text = cacheFile.readText()
            assertFalse(text.contains("Secret"))
            assertFalse(text.contains("Private"))
            val memory = MemoryBytes(file)
            val again = service(cacheFile).chaptersFor(1L, "Private Folder/Secret Name.mkv", "Secret Name.mkv") { source(memory) }
            assertEquals(expected, again)
            assertEquals(0, memory.readCount)
        }

    @Test
    fun `a broken cache file is the same as no cache`() =
        runBlocking {
            val cacheFile = File(folder.root, "chapters_2.json").apply { writeText("{not json") }
            assertEquals(expected, service(cacheFile).chaptersFor(2L, "x.mkv", "x.mkv") { source(MemoryBytes(file)) })
        }

    @Test
    fun `the cache key differs by source, path, size and time`() {
        val keys =
            setOf(
                ChapterCache.key(1, "a", 10, 5),
                ChapterCache.key(2, "a", 10, 5),
                ChapterCache.key(1, "b", 10, 5),
                ChapterCache.key(1, "a", 11, 5),
                ChapterCache.key(1, "a", 10, 6),
            )
        assertEquals(5, keys.size)
    }

    @Test
    fun `the oldest cache entries go first`() {
        val cache = ChapterCache(null, maxEntries = 2)
        cache.put("a", listOf(ChapterMark("A", 1)))
        cache.put("b", emptyList())
        cache.put("c", emptyList())
        assertEquals(null, cache.get("a"))
        assertEquals(emptyList<ChapterMark>(), cache.get("b"))
        assertEquals(emptyList<ChapterMark>(), cache.get("c"))
    }
}
