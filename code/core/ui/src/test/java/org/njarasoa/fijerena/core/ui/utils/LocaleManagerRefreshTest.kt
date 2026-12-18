package org.njarasoa.fijerena.core.ui.utils

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.core.network.AppSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The nav hosts call [LocaleManager.refresh] after a switch that already called it: that must stay harmless. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocaleManagerRefreshTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = AppSettings(context).apply { activeProfileId = "admin" }

    private fun restartsDuring(
        scope: kotlinx.coroutines.test.TestScope,
        action: () -> Unit,
    ): Int {
        var restarts = 0
        val job = scope.launch(UnconfinedTestDispatcher(scope.testScheduler)) { LocaleManager.changes.collect { restarts++ } }
        action()
        job.cancel()
        return restarts
    }

    @Test
    fun `refresh restarts nothing while the language in use is right, and once when a profile changes it`() =
        runTest {
            LocaleManager.updateLocale(context, "en")
            assertEquals(0, restartsDuring(this) { LocaleManager.refresh(context) })

            settings.setUiLanguage("kid", "mg")
            settings.activeProfileId = "kid"
            assertEquals(1, restartsDuring(this) { repeat(2) { LocaleManager.refresh(context) } })
            assertEquals("mg", LocaleManager.currentLanguage)
        }
}
