package ca.kpu.visitwise.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * JUnit rule that swaps the Android main thread dispatcher for a test dispatcher.
 *
 * viewModelScope runs on Dispatchers.Main, which does not exist in a plain JVM unit test.
 * An unconfined test dispatcher also runs launched coroutines straight away, so a test can
 * check the result right after calling a ViewModel action.
 */
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
