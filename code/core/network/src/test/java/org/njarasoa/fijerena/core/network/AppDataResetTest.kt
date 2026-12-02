package org.njarasoa.fijerena.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Reset App deletes every file the app keeps, as a fresh install has none, and keeps the native libraries. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppDataResetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dataDir = File(context.applicationInfo.dataDir)

    private fun file(
        dir: String,
        name: String,
    ): File = File(dataDir, "$dir/$name").apply { parentFile?.mkdirs() }.also { it.writeText("x") }

    @Test
    fun `everything in the data folder goes, the native libraries stay`() {
        val data =
            listOf(
                file("databases", "providers.db"),
                file("databases", "xtream_v2.db-wal"),
                file("shared_prefs", "app_settings.xml"),
                file("files", "epg/guide.xml"),
                file("cache", "images/poster.jpg"),
                file("no_backup", "androidx.work.workdb"),
            )
        val lib = file("lib", "libffmpeg.so")
        val external = context.getExternalFilesDir(null)?.let { File(it, "export.json").apply { writeText("x") } }

        AppDataReset.wipe(context)

        data.forEach { assertFalse("${it.path} is still there", it.exists()) }
        listOf("databases", "shared_prefs", "files", "cache", "no_backup").forEach { assertFalse(File(dataDir, it).exists()) }
        assertTrue(lib.exists())
        external?.let { assertFalse(it.exists()) }
    }

    @Test
    fun `the folders it deletes leave out lib`() {
        file("lib", "libffmpeg.so")
        file("databases", "providers.db")

        val names = AppDataReset.dataDirs(context).map { it.name }

        assertTrue("databases" in names)
        assertEquals(emptyList<String>(), names.filter { it == "lib" })
    }
}
