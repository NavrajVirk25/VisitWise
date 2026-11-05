package ca.kpu.visitwise.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * Collects [flow] for the rest of the test and stops when the test ends.
 *
 * A ViewModel's uiState only reads the database while someone collects it (WhileSubscribed),
 * as the Activity does, so ViewModel tests call this first.
 */
fun TestScope.collectInBackground(flow: Flow<*>) {
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect() }
}
