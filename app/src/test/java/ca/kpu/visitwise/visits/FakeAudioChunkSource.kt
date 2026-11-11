package ca.kpu.visitwise.visits

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Stand-in for the microphone: the test hands on events with [emit]. [finish] ends the
 * recording, like the real one after its last piece.
 */
class FakeAudioChunkSource : AudioChunkSource {
    private val events = Channel<AudioEvent>(Channel.UNLIMITED)

    var finished = false
        private set

    fun emit(event: AudioEvent) {
        events.trySend(event)
    }

    override fun record(): Flow<AudioEvent> = events.receiveAsFlow()

    override fun finish() {
        finished = true
        events.close()
    }
}
