package org.njarasoa.fijerena.testing

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import org.njarasoa.fijerena.core.ui.di.AppContainer

/**
 * A profile switch that stays running until [release]: [AppContainer.switchProfile] waits for it.
 * [start] puts it in place and [stop] takes it away; a test calls [stop] in its @After.
 */
class SwitchHold {
    private val gate = CompletableDeferred<Unit>()

    fun start() {
        mockkObject(AppContainer.Companion)
        val container = mockk<AppContainer>(relaxed = true)
        every { AppContainer.getInstance(any<Context>()) } returns container
        coEvery { container.switchProfile(any()) } coAnswers { gate.await() }
    }

    fun release() {
        gate.complete(Unit)
    }

    fun stop() {
        release()
        unmockkObject(AppContainer.Companion)
    }
}

/** The activity's back dispatcher, read from inside a screen under test, so a test can see whether Back is held. */
class BackProbe {
    private var dispatcher: OnBackPressedDispatcher? = null

    /** Whether a back handler is on: a Back press would be taken by it and not leave the screen. */
    val held: Boolean get() = checkNotNull(dispatcher) { "Read inside a screen first" }.hasEnabledCallbacks()

    @Composable
    fun Provide(content: @Composable () -> Unit) {
        dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
        content()
    }
}
