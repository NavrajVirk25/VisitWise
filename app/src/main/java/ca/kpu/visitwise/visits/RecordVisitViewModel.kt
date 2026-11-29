package ca.kpu.visitwise.visits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.repository.TranscribeResult
import ca.kpu.visitwise.data.repository.TranscriptionRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * A follow-up added on the record form but not saved yet.
 *
 * @property dueDate Optional day it should be done by.
 */
data class FollowUpDraft(
    val text: String,
    val dueDate: LocalDate? = null,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * Everything typed on the record form so far, kept as typed.
 *
 * Serializable so the whole draft can be stored in a [SavedStateHandle] and survive rotation
 * and the system closing the app in the background. Every field type is itself Serializable.
 *
 * @property followUps Follow-ups already added to the list below the notes.
 * @property newFollowUpText Text in the "new follow-up" field, not yet added to the list.
 * @property newFollowUpDueDate Due date picked for the new follow-up, if any.
 * @property plannedVisitId The planned visit the user said they are recording, or null when this
 * is a new visit. Saving then completes that planned visit instead of adding another.
 * @property plannedPromptDismissed True once the user answered No to "Is this your planned
 * visit?", so the question is not asked again.
 * @property transcript The conversation, filled by live transcription (one line per piece of
 * speech, with no speaker names), typed or pasted.
 * @property doctorAgreedToRecording True once the patient confirmed that the doctor agreed to
 * the visit being transcribed. Asked once per visit, before listening first starts.
 */
data class VisitDraft(
    val date: LocalDate,
    val reason: String = "",
    val doctorName: String = "",
    val notes: String = "",
    val followUps: List<FollowUpDraft> = emptyList(),
    val newFollowUpText: String = "",
    val newFollowUpDueDate: LocalDate? = null,
    val plannedVisitId: Long? = null,
    val plannedPromptDismissed: Boolean = false,
    val transcript: String = "",
    val doctorAgreedToRecording: Boolean = false,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/** Which speech-to-text is doing the listening. */
enum class TranscriptionEngine {
    /** Checking whether Whisper is running on the computer. */
    CHOOSING,

    /**
     * Whisper on the user's computer: the phone records, cuts the audio at pauses and sends the
     * pieces there. Much more accurate, and it keeps recording through rotation.
     */
    WHISPER,

    /** The phone's own speech recogniser, used when Whisper is not running. */
    ANDROID,
}

/**
 * The state of live transcription. Kept in memory only, not in the saved draft: after the system
 * closes the app, the microphone must never come back on by itself.
 *
 * @property isListening True while the screen should be listening. It survives rotation, so
 * listening carries on in the new screen.
 * @property partialText Words heard in the current stretch of speech, not yet in the transcript.
 * @property problem Why listening stopped by itself, or null.
 * @property silentStretches Listening sessions in a row that ended without hearing a word.
 * @property engine Which speech-to-text is listening, or null when not listening.
 * @property piecesInProgress Pieces of audio sent to Whisper whose words have not come back yet.
 * @property listeningSince When listening started, for the elapsed time on screen, or null when
 * not listening.
 */
data class TranscriptionState(
    val isListening: Boolean = false,
    val partialText: String = "",
    val problem: TranscriptionProblem? = null,
    val silentStretches: Int = 0,
    val engine: TranscriptionEngine? = null,
    val piecesInProgress: Int = 0,
    val listeningSince: Instant? = null,
) {
    /** True after listening stopped while Whisper is still writing down the last words. */
    val isFinishing: Boolean get() = !isListening && piecesInProgress > 0

    /**
     * True when listening has heard nothing for a while (two silent sessions, about 10 seconds),
     * so the screen warns that the microphone may not be picking anything up. On the emulator
     * that usually means its host microphone access is off, which resets on every restart.
     */
    val hearsNothing: Boolean get() = isListening && silentStretches >= SILENT_STRETCHES_FOR_WARNING

    private companion object {
        const val SILENT_STRETCHES_FOR_WARNING = 2
    }
}

/**
 * Everything the record-visit screen shows.
 *
 * @property today The latest date the date picker allows, since a recorded visit has happened.
 * @property plannedVisit The latest planned visit on or before today, if there is one.
 * @property invalidFields Fields to show an error on, filled when Save is pressed.
 * @property followUpError Why the new follow-up could not be added, or null.
 * @property isSaving True while the visit is being written, so Save cannot be pressed twice.
 * @property isSaved True once the visit is stored; the screen then closes.
 * @property isTranscriptShown True when the patient opened the transcript section, which is
 * closed at first so the screen stays simple: just Start and Stop.
 */
data class RecordVisitUiState(
    val draft: VisitDraft,
    val today: LocalDate,
    val transcription: TranscriptionState = TranscriptionState(),
    val plannedVisit: Visit? = null,
    val invalidFields: Set<VisitField> = emptySet(),
    val followUpError: ItemTextError? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val isTranscriptShown: Boolean = false,
) {
    /**
     * True when the transcript section is open: the patient opened it, or Save found the
     * transcript too long, an error that must not stay hidden.
     */
    val showTranscript: Boolean get() = isTranscriptShown || VisitField.TRANSCRIPT in invalidFields

    /** True when the screen should ask "Is this your visit planned for ...?". */
    val showPlannedPrompt: Boolean
        get() = plannedVisit != null && draft.plannedVisitId == null && !draft.plannedPromptDismissed

    /** The planned visit the user confirmed they are recording, or null. */
    val linkedPlannedVisit: Visit?
        get() = plannedVisit?.takeIf { it.id == draft.plannedVisitId }

    /**
     * True when leaving now would lose something hard to get back: a recording in progress (or
     * Whisper still writing down its last words), or a transcript or notes not saved yet. The
     * screen then asks before closing. Typed fields such as the reason are quick to type again,
     * so they alone do not count.
     */
    val hasUnsavedWork: Boolean
        get() = !isSaved && (
            transcription.isListening ||
                transcription.isFinishing ||
                draft.transcript.isNotBlank() ||
                draft.notes.isNotBlank()
            )
}

/**
 * Holds the record-visit form: keeps the typed input (also in [savedStateHandle]), offers to
 * complete a planned visit, builds the transcript from live speech, checks the input on Save,
 * and stores the visit with its follow-ups.
 *
 * Listening uses Whisper on the user's computer when it is running ([TranscriptionEngine]), and
 * the phone's own recogniser otherwise. For Whisper, this ViewModel records through
 * [AudioChunkSource] and sends each piece to [transcription], so recording carries on through
 * rotation. The phone's recogniser needs a Context, so the Activity runs it
 * ([VisitSpeechRecognizer]); this ViewModel decides whether it should be listening. Either way,
 * what was heard becomes transcript lines here, so that logic can be unit-tested.
 *
 * The doctor's name is personal information: it is stored on this phone only and must never be
 * sent to the AI summary.
 *
 * @param clock Source of today's date and of the time stored as each record's createdAt;
 * tests pass a fixed clock.
 */
class RecordVisitViewModel(
    private val repository: VisitRepository,
    private val transcription: TranscriptionRepository,
    private val newAudioSource: () -> AudioChunkSource,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())

    /** The recording of the current Whisper session, or null when Whisper is not listening. */
    private var whisperSource: AudioChunkSource? = null

    /** Records and writes down the current Whisper session; Save waits for it to finish. */
    private var whisperJob: Job? = null

    /** The form's current state. */
    val uiState: StateFlow<RecordVisitUiState> = _uiState.asStateFlow()

    init {
        // Keeps the planned visit up to date for as long as the form is open.
        viewModelScope.launch {
            repository.observePlannedVisitToRecord(_uiState.value.today).collect { planned ->
                _uiState.update { it.copy(plannedVisit = planned) }
            }
        }
    }

    /** Records the date picked for the visit. */
    fun onDateChanged(date: LocalDate) = updateDraft(VisitField.DATE) { it.copy(date = date) }

    /** Records a change to the reason for the visit. */
    fun onReasonChanged(reason: String) = updateDraft(VisitField.REASON) { it.copy(reason = reason) }

    /** Records a change to the doctor's name. */
    fun onDoctorNameChanged(name: String) = updateDraft(VisitField.DOCTOR_NAME) { it.copy(doctorName = name) }

    /** Records a change to the notes. */
    fun onNotesChanged(notes: String) = updateDraft(VisitField.NOTES) { it.copy(notes = notes) }

    /** Records a change to the transcript typed, pasted or edited by the patient. */
    fun onTranscriptChanged(transcript: String) =
        updateDraft(VisitField.TRANSCRIPT) { it.copy(transcript = transcript) }

    /** Opens or closes the transcript section (Show transcript / Hide transcript). */
    fun onTranscriptToggled() = setTranscriptShown(!_uiState.value.isTranscriptShown)

    /** Opens the transcript section so the patient can type or paste a transcript (Type instead). */
    fun onTypeInstead() = setTranscriptShown(true)

    /** The patient confirmed that the doctor agreed to the visit being transcribed. */
    fun onDoctorAgreedToRecording() = updateDraft { it.copy(doctorAgreedToRecording = true) }

    /**
     * Starts live transcription. Does nothing until the doctor's agreement is confirmed; when
     * the transcript is already full it shows that instead of listening.
     *
     * The Activity checks the microphone permission before calling this.
     */
    fun startListening() {
        val state = _uiState.value
        if (!state.draft.doctorAgreedToRecording || state.transcription.isListening) return
        if (state.draft.transcript.isFull()) {
            val full = TranscriptionState(problem = TranscriptionProblem.TRANSCRIPT_FULL)
            _uiState.update { it.copy(transcription = full) }
            return
        }
        val choosing = TranscriptionState(
            isListening = true,
            engine = TranscriptionEngine.CHOOSING,
            listeningSince = clock.instant(),
        )
        _uiState.update { it.copy(transcription = choosing) }
        viewModelScope.launch {
            val useWhisper = transcription.isAvailable()
            // The patient may have stopped while the check ran.
            if (!_uiState.value.transcription.isListening) return@launch
            if (useWhisper) {
                startWhisperSession()
            } else {
                _uiState.update { it.copy(transcription = it.transcription.copy(engine = TranscriptionEngine.ANDROID)) }
            }
        }
    }

    /**
     * Records with [newAudioSource] and sends each piece of speech to Whisper, one at a time and
     * in order, so the transcript fills in during the visit.
     */
    private fun startWhisperSession() {
        val source = newAudioSource()
        whisperSource = source
        _uiState.update { it.copy(transcription = it.transcription.copy(engine = TranscriptionEngine.WHISPER)) }
        val pieces = Channel<AudioEvent.Speech>(Channel.UNLIMITED)
        whisperJob = viewModelScope.launch {
            val writer = launch { for (piece in pieces) writeDown(piece) }
            source.record().collect { event ->
                when (event) {
                    is AudioEvent.Speech -> {
                        changePiecesInProgress(+1)
                        pieces.send(event)
                    }
                    AudioEvent.Silence -> onSpeechSilence()
                    AudioEvent.MicrophoneUnavailable -> stopTranscription(TranscriptionProblem.MICROPHONE)
                }
            }
            pieces.close()
            writer.join()
            if (whisperSource === source) whisperSource = null
        }
    }

    /**
     * Has Whisper transcribe [piece] and adds the words to the transcript. If Whisper stops
     * answering, listening stops and says so; the rest is skipped.
     */
    private suspend fun writeDown(piece: AudioEvent.Speech) {
        val failedAlready = _uiState.value.transcription.problem == TranscriptionProblem.WHISPER_UNREACHABLE
        val result = if (failedAlready) TranscribeResult.Failed else transcription.transcribe(piece.wav)
        changePiecesInProgress(-1)
        when (result) {
            is TranscribeResult.Success -> if (result.text.isNotBlank()) {
                updateDraft(VisitField.TRANSCRIPT) { draft ->
                    draft.copy(transcript = appendToTranscript(draft.transcript, result.text))
                }
                _uiState.update { it.copy(transcription = it.transcription.copy(silentStretches = 0)) }
                if (_uiState.value.draft.transcript.isFull()) stopTranscription(TranscriptionProblem.TRANSCRIPT_FULL)
            }
            TranscribeResult.Failed -> if (!failedAlready) stopTranscription(TranscriptionProblem.WHISPER_UNREACHABLE)
        }
    }

    private fun changePiecesInProgress(by: Int) {
        _uiState.update { state ->
            val transcription = state.transcription
            state.copy(transcription = transcription.copy(piecesInProgress = transcription.piecesInProgress + by))
        }
    }

    /** Stops live transcription; words heard so far are kept in the transcript. */
    fun stopListening() = stopTranscription(problem = null)

    /** The patient left the screen while listening, so listening stops and says why. */
    fun onLeftScreen() {
        if (_uiState.value.transcription.isListening) stopTranscription(TranscriptionProblem.LEFT_SCREEN)
    }

    /** The patient refused the microphone permission. */
    fun onMicrophonePermissionDenied() = stopTranscription(TranscriptionProblem.PERMISSION_DENIED)

    /** The recogniser stopped by itself because of [problem]. */
    fun onSpeechStopped(problem: TranscriptionProblem) = stopTranscription(problem)

    /**
     * The screen is being recreated (for example on rotation) and its recogniser was stopped.
     * Words still in progress are kept; listening carries on in the new screen.
     */
    fun onSpeechInterrupted() = commitPartialText()

    /** Shows the words heard so far in the current stretch of speech. */
    fun onSpeechPartial(text: String) {
        if (!_uiState.value.transcription.isListening) return
        _uiState.update { it.copy(transcription = it.transcription.copy(partialText = text, silentStretches = 0)) }
    }

    /** A listening session heard no words; counted, so a long silence can be pointed out. */
    fun onSpeechSilence() {
        if (!_uiState.value.transcription.isListening) return
        _uiState.update { state ->
            val transcription = state.transcription
            state.copy(transcription = transcription.copy(silentStretches = transcription.silentStretches + 1))
        }
    }

    /**
     * Adds a finished stretch of speech to the transcript. Some recognisers send empty final
     * results after showing partial ones, so the partial text is used then.
     */
    fun onSpeechFinal(text: String) {
        if (!_uiState.value.transcription.isListening) return
        val heard = text.ifBlank { _uiState.value.transcription.partialText }
        commitHeard(heard)
        if (heard.isNotBlank()) _uiState.update { it.copy(transcription = it.transcription.copy(silentStretches = 0)) }
        if (_uiState.value.draft.transcript.isFull()) stopTranscription(TranscriptionProblem.TRANSCRIPT_FULL)
    }

    /** Records a change to the new follow-up's text and clears its error. */
    fun onNewFollowUpTextChanged(text: String) {
        updateDraft { it.copy(newFollowUpText = text) }
        _uiState.update { it.copy(followUpError = null) }
    }

    /** Records the new follow-up's due date, or clears it when [date] is null. */
    fun onNewFollowUpDueDateChanged(date: LocalDate?) = updateDraft { it.copy(newFollowUpDueDate = date) }

    /** Adds the new follow-up to the list if its text is valid, and empties the fields for the next one. */
    fun addFollowUp() {
        val draft = _uiState.value.draft
        val error = validateFollowUp(draft.newFollowUpText)
        if (error != null) {
            _uiState.update { it.copy(followUpError = error) }
            return
        }
        updateDraft { it.withNewFollowUpAdded() }
    }

    /** Removes the follow-up at [index] in the list. */
    fun removeFollowUp(index: Int) = updateDraft { draft ->
        draft.copy(followUps = draft.followUps.filterIndexed { i, _ -> i != index })
    }

    /**
     * The user said this is the planned visit: saving will complete it. The date is set to the
     * planned date, and the planned reason is used unless the user already typed one.
     */
    fun confirmPlannedVisit() {
        val planned = _uiState.value.plannedVisit ?: return
        updateDraft(VisitField.DATE) { draft ->
            draft.copy(
                plannedVisitId = planned.id,
                date = planned.date,
                reason = draft.reason.ifBlank { planned.reason },
            )
        }
    }

    /** The user said this is a different visit: stop asking, and save it as a new visit. */
    fun dismissPlannedVisit() = updateDraft { it.copy(plannedVisitId = null, plannedPromptDismissed = true) }

    /**
     * Checks the form. If anything is invalid, marks those fields so the screen shows errors;
     * otherwise saves the visit with its follow-ups and sets [RecordVisitUiState.isSaved].
     *
     * Text still in the new follow-up field is saved as a follow-up too, so it is not lost
     * when the user forgets to press Add.
     */
    fun save() {
        if (_uiState.value.isSaving || _uiState.value.isSaved) return
        // Saving ends the recording; the words heard so far are saved with the visit.
        if (_uiState.value.transcription.isListening) stopListening()
        // Whisper may still be writing down the last words: wait for them, then save.
        val writing = whisperJob
        if (writing != null && writing.isActive) {
            _uiState.update { it.copy(isSaving = true) }
            viewModelScope.launch {
                writing.join()
                _uiState.update { it.copy(isSaving = false) }
                checkAndStore()
            }
            return
        }
        checkAndStore()
    }

    /** The second half of [save]: checks the form, then stores the visit or marks the errors. */
    private fun checkAndStore() {
        val state = _uiState.value
        val draft = state.draft
        val invalid = validateVisitInput(
            status = VisitStatus.COMPLETED,
            date = draft.date,
            reason = draft.reason,
            today = state.today,
            doctorName = draft.doctorName,
            notes = draft.notes,
            transcript = draft.transcript,
        )
        val followUpError = draft.newFollowUpText.takeIf { it.isNotBlank() }?.let(::validateFollowUp)
        if (invalid.isNotEmpty() || followUpError != null) {
            _uiState.update { it.copy(invalidFields = invalid, followUpError = followUpError) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            store(draft.withNewFollowUpAdded(), state.linkedPlannedVisit)
            _uiState.update { it.copy(isSaving = false, isSaved = true) }
        }
    }

    /** Completes [plannedVisit] with the form's details, or adds a new visit when it is null. */
    private suspend fun store(draft: VisitDraft, plannedVisit: Visit?) {
        val now = clock.instant()
        val followUps = draft.followUps.map { it.toItem(now) }
        if (plannedVisit != null) {
            repository.completePlannedVisit(draft.applyTo(plannedVisit), followUps)
        } else {
            val newVisit = Visit(status = VisitStatus.COMPLETED, date = draft.date, reason = "", createdAt = now)
            repository.saveVisitWithItems(draft.applyTo(newVisit), followUps)
        }
    }

    /**
     * Ends listening with [problem] (null when the patient stopped it), keeping any words still
     * in progress in the transcript.
     */
    private fun stopTranscription(problem: TranscriptionProblem?) {
        commitPartialText()
        // Whisper hands on what it was still collecting, then stops; those words still arrive.
        whisperSource?.finish()
        _uiState.update {
            val piecesInProgress = it.transcription.piecesInProgress
            it.copy(transcription = TranscriptionState(problem = problem, piecesInProgress = piecesInProgress))
        }
    }

    /** Moves the words still in progress into the transcript. */
    private fun commitPartialText() = commitHeard(_uiState.value.transcription.partialText)

    /** Adds [heard] to the transcript and clears the partial text. */
    private fun commitHeard(heard: String) {
        if (heard.isNotBlank()) {
            updateDraft(VisitField.TRANSCRIPT) { draft ->
                draft.copy(transcript = appendToTranscript(draft.transcript, heard))
            }
        }
        _uiState.update { it.copy(transcription = it.transcription.copy(partialText = "")) }
    }

    /** True when no more speech fits in this transcript. */
    private fun String.isFull(): Boolean = trim().length >= VisitInputLimits.TRANSCRIPT_MAX_LENGTH

    /**
     * A saved draft and transcript section (after rotation or the app being closed), or a new
     * draft dated today with the section closed.
     */
    private fun initialState(): RecordVisitUiState {
        val today = LocalDate.now(clock)
        val draft = savedStateHandle[KEY_DRAFT] ?: VisitDraft(date = today)
        val isTranscriptShown = savedStateHandle[KEY_TRANSCRIPT_SHOWN] ?: false
        return RecordVisitUiState(draft = draft, today = today, isTranscriptShown = isTranscriptShown)
    }

    /** Opens or closes the transcript section, remembering it in [savedStateHandle]. */
    private fun setTranscriptShown(shown: Boolean) {
        savedStateHandle[KEY_TRANSCRIPT_SHOWN] = shown
        _uiState.update { it.copy(isTranscriptShown = shown) }
    }

    /**
     * Applies [transform] to the draft, stores the result in [savedStateHandle], and clears the
     * error on [editedField], since the user is now fixing it.
     */
    private fun updateDraft(editedField: VisitField? = null, transform: (VisitDraft) -> VisitDraft) {
        val draft = transform(_uiState.value.draft)
        savedStateHandle[KEY_DRAFT] = draft
        _uiState.update { it.copy(draft = draft, invalidFields = it.invalidFields - setOfNotNull(editedField)) }
    }

    /** Moves the new follow-up (if any text was typed) into the list and empties its fields. */
    private fun VisitDraft.withNewFollowUpAdded(): VisitDraft {
        if (newFollowUpText.isBlank()) return this
        val added = FollowUpDraft(text = newFollowUpText.trim(), dueDate = newFollowUpDueDate)
        return copy(followUps = followUps + added, newFollowUpText = "", newFollowUpDueDate = null)
    }

    /**
     * Copies the form's details onto [visit] as a completed visit. Empty optional fields are
     * stored as null rather than as empty text.
     */
    private fun VisitDraft.applyTo(visit: Visit): Visit = visit.copy(
        status = VisitStatus.COMPLETED,
        date = date,
        reason = reason.trim(),
        doctorName = doctorName.trim().ifEmpty { null },
        notes = notes.trim().ifEmpty { null },
        transcript = transcript.trim().ifEmpty { null },
    )

    private fun FollowUpDraft.toItem(createdAt: Instant): VisitItem =
        VisitItem(type = VisitItemType.FOLLOW_UP, text = text, dueDate = dueDate, createdAt = createdAt)

    companion object {
        /** SavedStateHandle key for the [VisitDraft]. */
        private const val KEY_DRAFT = "visit_draft"

        /** SavedStateHandle key for whether the transcript section is open. */
        private const val KEY_TRANSCRIPT_SHOWN = "transcript_shown"

        /** Creates this ViewModel with the shared repository and clock from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                RecordVisitViewModel(
                    container.visitRepository,
                    container.transcriptionRepository,
                    ::MicrophoneChunkSource,
                    createSavedStateHandle(),
                    container.clock,
                )
            }
        }
    }
}
