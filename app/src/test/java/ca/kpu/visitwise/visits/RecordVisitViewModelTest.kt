package ca.kpu.visitwise.visits

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.remote.FakeWhisperApi
import ca.kpu.visitwise.data.repository.TranscriptionRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.ZoneOffset

/** Checks the record-visit form: defaults, validation, follow-ups, planned visits, transcription and saving. */
class RecordVisitViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(TEST_VISIT_NOW, ZoneOffset.UTC)
    private val tables = FakeVisitTables()
    private val repository = VisitRepository(tables.visitDao, tables.visitItemDao)
    private val savedStateHandle = SavedStateHandle()

    // Whisper is "not running" unless a test turns it on, so the phone's recogniser is tested.
    private val whisper = FakeWhisperApi(isDown = true)
    private val microphone = FakeAudioChunkSource()
    private lateinit var viewModel: RecordVisitViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun newForm_isDatedTodayAndEmpty() {
        val state = viewModel.uiState.value

        assertEquals(TEST_VISIT_TODAY, state.draft.date)
        assertEquals("", state.draft.reason)
        assertTrue(state.draft.followUps.isEmpty())
        assertFalse(state.showPlannedPrompt)
    }

    @Test
    fun save_withoutReason_marksReasonAndSavesNothing() {
        viewModel.save()

        assertEquals(setOf(VisitField.REASON), viewModel.uiState.value.invalidFields)
        assertTrue(tables.allVisits.isEmpty())
    }

    @Test
    fun save_futureDate_marksDate() {
        viewModel.onReasonChanged("Check-up")
        viewModel.onDateChanged(TEST_VISIT_TODAY.plusDays(1))

        viewModel.save()

        assertEquals(setOf(VisitField.DATE), viewModel.uiState.value.invalidFields)
    }

    @Test
    fun editingField_clearsItsError() {
        viewModel.save()

        viewModel.onReasonChanged("C")

        assertTrue(viewModel.uiState.value.invalidFields.isEmpty())
    }

    @Test
    fun addFollowUp_blank_showsError() {
        viewModel.onNewFollowUpTextChanged("   ")

        viewModel.addFollowUp()

        assertEquals(ItemTextError.BLANK, viewModel.uiState.value.followUpError)
        assertTrue(viewModel.uiState.value.draft.followUps.isEmpty())
    }

    @Test
    fun addFollowUp_addsItAndEmptiesTheFields() {
        val due = TEST_VISIT_TODAY.plusDays(7)
        viewModel.onNewFollowUpTextChanged(" Book a blood test ")
        viewModel.onNewFollowUpDueDateChanged(due)

        viewModel.addFollowUp()

        val draft = viewModel.uiState.value.draft
        assertEquals(listOf(FollowUpDraft("Book a blood test", due)), draft.followUps)
        assertEquals("", draft.newFollowUpText)
        assertNull(draft.newFollowUpDueDate)
    }

    @Test
    fun removeFollowUp_removesOnlyThatOne() {
        addFollowUp("First")
        addFollowUp("Second")
        addFollowUp("Third")

        viewModel.removeFollowUp(1)

        assertEquals(listOf("First", "Third"), viewModel.uiState.value.draft.followUps.map { it.text })
    }

    @Test
    fun save_storesCompletedVisitWithFollowUps() {
        viewModel.onDateChanged(TEST_VISIT_TODAY.minusDays(1))
        viewModel.onReasonChanged("  Blood pressure check ")
        viewModel.onDoctorNameChanged("   ")
        viewModel.onNotesChanged("Keep the same dose.")
        addFollowUp("Book a blood test")
        // Typed but Add was not pressed: still saved.
        viewModel.onNewFollowUpTextChanged("Buy a home monitor")

        viewModel.save()

        val visit = tables.allVisits.single()
        assertEquals(VisitStatus.COMPLETED, visit.status)
        assertEquals(TEST_VISIT_TODAY.minusDays(1), visit.date)
        assertEquals("Blood pressure check", visit.reason)
        assertNull(visit.doctorName)
        assertEquals("Keep the same dose.", visit.notes)
        assertEquals(listOf("Book a blood test", "Buy a home monitor"), tables.allItems.map { it.text })
        assertTrue(tables.allItems.all { it.visitId == visit.id && it.type == VisitItemType.FOLLOW_UP })
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun plannedVisitDueToday_isOffered() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY))

        assertTrue(viewModel.uiState.value.showPlannedPrompt)
    }

    @Test
    fun plannedVisitInFuture_isNotOffered() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY.plusDays(1)))

        assertFalse(viewModel.uiState.value.showPlannedPrompt)
    }

    @Test
    fun confirmPlannedVisit_thenSave_completesItAndKeepsItsQuestions() = runTest {
        val plannedDate = TEST_VISIT_TODAY.minusDays(2)
        val plannedId = tables.visitDao.insert(plannedVisit(plannedDate, reason = "Diabetes review"))
        tables.visitItemDao.insert(question("Can I lower my dose?", visitId = plannedId))

        viewModel.confirmPlannedVisit()

        val draft = viewModel.uiState.value.draft
        assertEquals(plannedDate, draft.date)
        assertEquals("Diabetes review", draft.reason)
        assertFalse(viewModel.uiState.value.showPlannedPrompt)

        addFollowUp("Book a blood test")
        viewModel.save()

        val visit = tables.allVisits.single()
        assertEquals(plannedId, visit.id)
        assertEquals(VisitStatus.COMPLETED, visit.status)
        assertEquals(
            setOf(VisitItemType.QUESTION, VisitItemType.FOLLOW_UP),
            tables.allItems.filter { it.visitId == plannedId }.map { it.type }.toSet(),
        )
    }

    @Test
    fun confirmPlannedVisit_keepsReasonAlreadyTyped() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY, reason = "Planned reason"))
        viewModel.onReasonChanged("My own reason")

        viewModel.confirmPlannedVisit()

        assertEquals("My own reason", viewModel.uiState.value.draft.reason)
    }

    @Test
    fun dismissPlannedVisit_savesANewVisit() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY))
        viewModel.dismissPlannedVisit()
        viewModel.onReasonChanged("Walk-in clinic")

        viewModel.save()

        assertFalse(viewModel.uiState.value.showPlannedPrompt)
        assertEquals(
            listOf(VisitStatus.PLANNED, VisitStatus.COMPLETED),
            tables.allVisits.map { it.status },
        )
    }

    @Test
    fun draft_isRestoredFromSavedState() {
        viewModel.onReasonChanged("Check-up")
        addFollowUp("Book a blood test")

        // A new ViewModel with the same SavedStateHandle is what Android builds after rotation
        // or after it closed the app in the background and the user came back.
        val restored = createViewModel().uiState.value.draft

        assertEquals("Check-up", restored.reason)
        assertEquals(listOf("Book a blood test"), restored.followUps.map { it.text })
    }

    @Test
    fun startListening_beforeDoctorAgreed_doesNothing() {
        viewModel.startListening()

        assertFalse(viewModel.uiState.value.transcription.isListening)
    }

    @Test
    fun newForm_hasNothingToLose() {
        assertFalse(viewModel.uiState.value.hasUnsavedWork)
    }

    @Test
    fun reasonAlone_isNotWorthAskingAbout() {
        viewModel.onReasonChanged("Check-up")

        assertFalse(viewModel.uiState.value.hasUnsavedWork)
    }

    @Test
    fun whileListening_hasUnsavedWork() {
        startListening()

        assertTrue(viewModel.uiState.value.hasUnsavedWork)
    }

    @Test
    fun typedNotesOrTranscript_areUnsavedWork() {
        viewModel.onNotesChanged("Keep the same dose.")
        assertTrue(viewModel.uiState.value.hasUnsavedWork)

        viewModel.onNotesChanged("")
        viewModel.onTranscriptChanged("What brings you in today?")
        assertTrue(viewModel.uiState.value.hasUnsavedWork)
    }

    @Test
    fun blankNotesAndTranscript_areNotUnsavedWork() {
        viewModel.onNotesChanged("   ")
        viewModel.onTranscriptChanged("\n")

        assertFalse(viewModel.uiState.value.hasUnsavedWork)
    }

    @Test
    fun afterSaving_nothingIsLost() {
        viewModel.onReasonChanged("Check-up")
        viewModel.onNotesChanged("Keep the same dose.")

        viewModel.save()

        assertFalse(viewModel.uiState.value.hasUnsavedWork)
    }

    @Test
    fun speech_isAddedOneLinePerPiece_withNoSpeakerNames() {
        startListening()

        viewModel.onSpeechPartial("what brings")
        viewModel.onSpeechFinal("what brings you in today?")
        viewModel.onSpeechFinal("my knee is sore")

        val state = viewModel.uiState.value
        assertEquals("What brings you in today?\nMy knee is sore", state.draft.transcript)
        assertEquals("", state.transcription.partialText)
        assertTrue(state.transcription.isListening)
    }

    @Test
    fun partialText_isShownUntilFinal() {
        startListening()

        viewModel.onSpeechPartial("take one tablet")

        assertEquals("take one tablet", viewModel.uiState.value.transcription.partialText)
        assertEquals("", viewModel.uiState.value.draft.transcript)
    }

    @Test
    fun emptyFinalResult_usesThePartialText() {
        startListening()
        viewModel.onSpeechPartial("bring your readings")

        viewModel.onSpeechFinal("")

        assertEquals("Bring your readings", viewModel.uiState.value.draft.transcript)
    }

    @Test
    fun stopListening_keepsWordsInProgress() {
        startListening()
        viewModel.onSpeechPartial("in four weeks")

        viewModel.stopListening()

        val state = viewModel.uiState.value
        assertFalse(state.transcription.isListening)
        assertNull(state.transcription.problem)
        assertEquals("In four weeks", state.draft.transcript)
    }

    @Test
    fun speechAfterStopping_isIgnored() {
        startListening()
        viewModel.stopListening()

        viewModel.onSpeechPartial("late words")
        viewModel.onSpeechFinal("late words")

        assertEquals("", viewModel.uiState.value.draft.transcript)
        assertEquals("", viewModel.uiState.value.transcription.partialText)
    }

    @Test
    fun recognizerError_stopsAndShowsWhy() {
        startListening()
        viewModel.onSpeechPartial("check the label")

        viewModel.onSpeechStopped(TranscriptionProblem.NO_CONNECTION)

        val transcription = viewModel.uiState.value.transcription
        assertFalse(transcription.isListening)
        assertEquals(TranscriptionProblem.NO_CONNECTION, transcription.problem)
        assertEquals("Check the label", viewModel.uiState.value.draft.transcript)
    }

    @Test
    fun leavingTheScreen_stopsWithAReason_butOnlyWhileListening() {
        viewModel.onLeftScreen()
        assertNull(viewModel.uiState.value.transcription.problem)

        startListening()
        viewModel.onLeftScreen()

        assertFalse(viewModel.uiState.value.transcription.isListening)
        assertEquals(TranscriptionProblem.LEFT_SCREEN, viewModel.uiState.value.transcription.problem)
    }

    @Test
    fun rotation_keepsListeningAndKeepsWordsInProgress() {
        startListening()
        viewModel.onSpeechPartial("some people get swollen ankles")

        viewModel.onSpeechInterrupted()

        val state = viewModel.uiState.value
        assertTrue(state.transcription.isListening)
        assertEquals("Some people get swollen ankles", state.draft.transcript)
    }

    @Test
    fun startListening_clearsAnEarlierProblem() {
        viewModel.onDoctorAgreedToRecording()
        viewModel.onMicrophonePermissionDenied()
        assertEquals(TranscriptionProblem.PERMISSION_DENIED, viewModel.uiState.value.transcription.problem)

        viewModel.startListening()

        assertNull(viewModel.uiState.value.transcription.problem)
        assertTrue(viewModel.uiState.value.transcription.isListening)
    }

    @Test
    fun fullTranscript_stopsListening() {
        val almostFull = "a".repeat(VisitInputLimits.TRANSCRIPT_MAX_LENGTH - 5)
        viewModel.onTranscriptChanged(almostFull)
        startListening()

        viewModel.onSpeechFinal("one more sentence")

        assertFalse(viewModel.uiState.value.transcription.isListening)
        assertEquals(TranscriptionProblem.TRANSCRIPT_FULL, viewModel.uiState.value.transcription.problem)
    }

    @Test
    fun fullTranscript_doesNotStartListening() {
        viewModel.onTranscriptChanged("a".repeat(VisitInputLimits.TRANSCRIPT_MAX_LENGTH))

        startListening()

        assertFalse(viewModel.uiState.value.transcription.isListening)
        assertEquals(TranscriptionProblem.TRANSCRIPT_FULL, viewModel.uiState.value.transcription.problem)
    }

    @Test
    fun save_whileListening_stopsAndSavesTheTranscriptWithWordsInProgress() {
        viewModel.onReasonChanged("Blood pressure check")
        startListening()
        viewModel.onSpeechFinal("it's 148 over 92")
        viewModel.onSpeechPartial("that's higher than we'd like")

        viewModel.save()

        assertFalse(viewModel.uiState.value.transcription.isListening)
        assertEquals(
            "It's 148 over 92\nThat's higher than we'd like",
            tables.allVisits.single().transcript,
        )
    }

    @Test
    fun save_pastedTranscript_isTrimmed() {
        viewModel.onReasonChanged("Check-up")
        viewModel.onTranscriptChanged("  Doctor: Hello.\n  ")
        viewModel.save()
        assertEquals("Doctor: Hello.", tables.allVisits.single().transcript)
    }

    @Test
    fun save_withoutTranscript_storesNull() {
        viewModel.onReasonChanged("Check-up")
        viewModel.onTranscriptChanged("   ")

        viewModel.save()

        assertNull(tables.allVisits.single().transcript)
    }

    @Test
    fun save_tooLongTranscript_marksTranscript() {
        viewModel.onReasonChanged("Check-up")
        viewModel.onTranscriptChanged("a".repeat(VisitInputLimits.TRANSCRIPT_MAX_LENGTH + 1))

        viewModel.save()

        assertEquals(setOf(VisitField.TRANSCRIPT), viewModel.uiState.value.invalidFields)
        assertTrue(tables.allVisits.isEmpty())
        // The closed transcript opens, so the error is not hidden.
        assertTrue(viewModel.uiState.value.showTranscript)
    }

    @Test
    fun transcriptAgreementAndOpenSection_areRestoredFromSavedState_butListeningIsNot() {
        startListening()
        viewModel.onSpeechFinal("thank you, doctor")
        viewModel.onTranscriptToggled()

        // After the system closes the app, the microphone must not come back on by itself.
        val restored = createViewModel().uiState.value

        assertEquals("Thank you, doctor", restored.draft.transcript)
        assertTrue(restored.draft.doctorAgreedToRecording)
        assertTrue(restored.isTranscriptShown)
        assertFalse(restored.transcription.isListening)
        assertNull(restored.transcription.listeningSince)
    }

    @Test
    fun transcriptSection_isClosedAtFirst_andOpensAndCloses() {
        assertFalse(viewModel.uiState.value.showTranscript)

        viewModel.onTranscriptToggled()
        assertTrue(viewModel.uiState.value.showTranscript)

        viewModel.onTranscriptToggled()
        assertFalse(viewModel.uiState.value.showTranscript)
    }

    @Test
    fun typeInstead_opensTheTranscript_andKeepsItOpen() {
        viewModel.onTypeInstead()
        viewModel.onTypeInstead()

        assertTrue(viewModel.uiState.value.showTranscript)
    }

    @Test
    fun listening_recordsWhenItStarted_forTheTimer_andClearsItOnStop() {
        startListening()
        assertEquals(TEST_VISIT_NOW, viewModel.uiState.value.transcription.listeningSince)

        viewModel.stopListening()

        assertNull(viewModel.uiState.value.transcription.listeningSince)
    }

    @Test
    fun longSilence_warnsThatNothingIsHeard() {
        startListening()

        viewModel.onSpeechSilence()
        assertFalse(viewModel.uiState.value.transcription.hearsNothing)
        viewModel.onSpeechSilence()

        assertTrue(viewModel.uiState.value.transcription.hearsNothing)
    }

    @Test
    fun speechAfterSilence_clearsTheWarning() {
        startListening()
        viewModel.onSpeechSilence()
        viewModel.onSpeechSilence()

        viewModel.onSpeechPartial("hello")

        assertFalse(viewModel.uiState.value.transcription.hearsNothing)
    }

    @Test
    fun silenceWhileNotListening_isIgnored() {
        viewModel.onSpeechSilence()
        viewModel.onSpeechSilence()

        assertEquals(0, viewModel.uiState.value.transcription.silentStretches)
        assertFalse(viewModel.uiState.value.transcription.hearsNothing)
    }

    private fun startListening() {
        viewModel.onDoctorAgreedToRecording()
        viewModel.startListening()
    }

    private fun addFollowUp(text: String) {
        viewModel.onNewFollowUpTextChanged(text)
        viewModel.addFollowUp()
    }

    @Test
    fun whisperNotRunning_usesThePhonesRecogniser() {
        startListening()

        assertEquals(TranscriptionEngine.ANDROID, viewModel.uiState.value.transcription.engine)
    }

    @Test
    fun whisperRunning_writesDownEachPieceOnItsOwnLine() {
        whisper.isDown = false
        whisper.replies += listOf("It's 148 over 92.", "Is that serious?")
        startListening()
        assertEquals(TranscriptionEngine.WHISPER, viewModel.uiState.value.transcription.engine)

        microphone.emit(AudioEvent.Speech(ByteArray(10)))
        microphone.emit(AudioEvent.Speech(ByteArray(10)))

        assertEquals("It's 148 over 92.\nIs that serious?", viewModel.uiState.value.draft.transcript)
    }

    @Test
    fun whisperSilence_warnsThatNothingIsHeard() {
        whisper.isDown = false
        startListening()

        microphone.emit(AudioEvent.Silence)
        microphone.emit(AudioEvent.Silence)

        assertTrue(viewModel.uiState.value.transcription.hearsNothing)
        assertEquals(0, whisper.received)
    }

    @Test
    fun whisperStopsAnswering_listeningStopsAndSaysWhy() {
        whisper.isDown = false
        startListening()
        whisper.isDown = true

        microphone.emit(AudioEvent.Speech(ByteArray(10)))

        val transcription = viewModel.uiState.value.transcription
        assertFalse(transcription.isListening)
        assertEquals(TranscriptionProblem.WHISPER_UNREACHABLE, transcription.problem)
        assertTrue(microphone.finished)
    }

    @Test
    fun stop_finishesTheRecording() {
        whisper.isDown = false
        startListening()

        viewModel.stopListening()

        assertTrue(microphone.finished)
        assertFalse(viewModel.uiState.value.transcription.isListening)
    }

    @Test
    fun microphoneUnavailable_stopsWithMicrophoneProblem() {
        whisper.isDown = false
        startListening()

        microphone.emit(AudioEvent.MicrophoneUnavailable)

        assertEquals(TranscriptionProblem.MICROPHONE, viewModel.uiState.value.transcription.problem)
    }

    @Test
    fun save_includesTheWhisperWords() {
        whisper.isDown = false
        whisper.replies += "Come back in four weeks."
        viewModel.onReasonChanged("Check-up")
        startListening()
        microphone.emit(AudioEvent.Speech(ByteArray(10)))

        viewModel.save()

        assertEquals("Come back in four weeks.", tables.allVisits.single().transcript)
    }

    private fun createViewModel() = RecordVisitViewModel(
        repository,
        TranscriptionRepository(whisper),
        { microphone },
        savedStateHandle,
        clock,
    )
}
