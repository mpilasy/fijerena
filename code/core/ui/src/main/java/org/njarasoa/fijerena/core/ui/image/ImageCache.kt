package org.njarasoa.fijerena.core.ui.image

import android.content.Context
import coil3.SingletonImageLoader
import java.io.File

/**
 * The posters and logos kept on disk (Coil's `DiskCache`, in cacheDir/[DIRECTORY]). Its limit is
 * 2% of the storage, from 64 MB to 512 MB (the low storage plan, LS-Q2): about 160 MB on an 8 GB
 * TV, so that a small TV keeps its space for the guide and the catalogue.
 */
object ImageCache {
    const val DIRECTORY = "image_cache"

    private const val MB = 1024L * 1024
    const val MIN_BYTES = 64L * MB
    const val MAX_BYTES = 512L * MB
    private const val PERCENT = 2

    const val MAX_MEMORY_BYTES = 64L * MB
    const val MAX_LOW_RAM_MEMORY_BYTES = 32L * MB
    const val LOW_RAM_DEVICE_BYTES = 2_684_354_560L // 2.5 GiB
    private const val MEMORY_PERCENT = 0.15
    private const val LOW_RAM_MEMORY_PERCENT = 0.10

    /**
     * Memory cache limit for decoded posters and logos: 15% of [maxHeapBytes] capped at
     * [MAX_MEMORY_BYTES], or 10% capped at [MAX_LOW_RAM_MEMORY_BYTES] on low-RAM devices.
     */
    fun maxMemoryBytes(
        maxHeapBytes: Long,
        lowRam: Boolean,
    ): Long {
        val percent = if (lowRam) LOW_RAM_MEMORY_PERCENT else MEMORY_PERCENT
        val cap = if (lowRam) MAX_LOW_RAM_MEMORY_BYTES else MAX_MEMORY_BYTES
        val bytes = minOf((maxHeapBytes * percent).toLong(), cap).coerceAtLeast(0L)
        return bytes
    }

    /** True when the device is reported as low-RAM or has at most [LOW_RAM_DEVICE_BYTES] of RAM. */
    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val lowRam =
            if (am != null) {
                val info = android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                am.isLowRamDevice || info.totalMem in 1L..LOW_RAM_DEVICE_BYTES
            } else {
                false
            }
        return lowRam
    }

    /** The limit on a storage of [totalBytes]. A size that the app cannot read (0) gives the minimum. */
    fun maxBytes(totalBytes: Long): Long = (totalBytes / 100 * PERCENT).coerceIn(MIN_BYTES, MAX_BYTES)

    /** The limit on the storage that holds [dir]. */
    fun maxBytes(dir: File): Long = maxBytes(dir.totalSpace)

    /**
     * Removes the decoded images from the memory cache only. Full-screen video shows no posters, so
     * the player frees them (up to [MAX_MEMORY_BYTES]); the screens reload them from the disk cache.
     */
    fun clearMemory(context: Context) {
        SingletonImageLoader.get(context).memoryCache?.clear()
    }

    /**
     * Removes every image from the memory cache and the disk cache. The screens download their
     * images again when they show them. Call it off the main thread.
     */
    fun clear(context: Context) {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }
}
