package ca.kpu.visitwise.visits

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.SpeechRecognizer
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.AllowedDays
import ca.kpu.visitwise.core.ConfirmDialogFragment
import ca.kpu.visitwise.core.LOCAL_NETWORK_PERMISSION
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.mediumDateText
import ca.kpu.visitwise.core.needsLocalNetworkPermission
import ca.kpu.visitwise.core.openAppSettings
import ca.kpu.visitwise.core.reattachDatePicker
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.core.showDatePicker
import ca.kpu.visitwise.core.showGrowingText
import ca.kpu.visitwise.databinding.ActivityRecordVisitBinding
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * Form for recording a visit: date, reason, optional doctor's name, a transcript, notes and a
 * list of follow-ups. If a planned visit is due today or earlier, it asks whether this is that
 * visit, and saving then completes it, keeping the questions written for it.
 * Closes itself once the visit is saved.
 *
 * The transcript can be filled by live transcription, with the doctor's agreement, or typed or
 * pasted. Recording takes one tap to start and one to stop: who said what is worked out later by
 * the AI summary, and the transcript stays tucked away unless the patient asks to see it.
 *
 * This screen owns the [VisitSpeechRecognizer], because it needs a Context, and keeps it in step
 * with [RecordVisitViewModel]: the ViewModel decides whether to listen, and builds the
 * transcript from what is heard. Leaving the screen stops listening; rotating does not. Back or
 * the up arrow first asks "Leave without saving?" when a recording, transcript or notes would
 * be lost.
 *
 * The typed input lives in [RecordVisitViewModel], so it survives rotation and the app being
 * closed in the background. The doctor's name is stored on this phone only and is never sent
 * to the AI.
 */
class RecordVisitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecordVisitBinding

    private val viewModel: RecordVisitViewModel by viewModels { RecordVisitViewModel.Factory }

    private lateinit var followUpAdapter: FollowUpDraftAdapter

    /** The speech recogniser, or null on phones without a speech service. */
    private var speechRecognizer: VisitSpeechRecognizer? = null

    /** When the listening shown by the timer started, so the timer is only reset when it changes. */
    private var shownListeningSince: Instant? = null

    /**
     * Asks before Back closes the screen and loses a recording, transcript or notes. It is only
     * enabled while there is something to lose, so otherwise Back leaves at once as usual,
     * with Android's predictive back animation.
     */
    private val leaveCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = askBeforeLeaving()
    }

    /**
     * Asks Android for the microphone and, on Android 17, for permission to reach Whisper on the
     * computer. Registered as a property, as the Activity Result API requires, so the answer still
     * arrives if the screen is recreated while Android asks. Only the microphone is needed to
     * listen: without the network permission, the phone's own recogniser is used instead.
     */
    private val listeningPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasMicrophonePermission()) viewModel.startListening() else onMicrophoneRefused()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityRecordVisitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        setUpToolbar(binding.appBar.toolbar, R.string.record_visit_title, showUpArrow = true)
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textTranscriptTitle, true)
        ViewCompat.setAccessibilityHeading(binding.textFollowUpsTitle, true)
        setCounterLimits()
        followUpAdapter = FollowUpDraftAdapter(onRemoveClick = viewModel::removeFollowUp)
        binding.listFollowUps.adapter = followUpAdapter
        createSpeechRecognizer()
        listenForInput()
        letLongFieldsScrollInsidePage()
        reattachDatePicker(VISIT_DATE_PICKER_TAG, viewModel::onDateChanged)
        reattachDatePicker(DUE_DATE_PICKER_TAG, viewModel::onNewFollowUpDueDateChanged)
        listenForDoctorsAgreement()
        onBackPressedDispatcher.addCallback(this, leaveCallback)
        listenForLeaveConfirmation()
        observeState()
    }

    /**
     * The toolbar's up arrow skips the Back callback (AppCompat opens the parent screen
     * directly), so it asks the same question here when there is something to lose.
     */
    override fun onSupportNavigateUp(): Boolean {
        if (!leaveCallback.isEnabled) return super.onSupportNavigateUp()
        askBeforeLeaving()
        return true
    }

    /**
     * Stops the microphone whenever the screen is no longer visible. On rotation the words in
     * progress are kept and listening carries on in the new screen; when the patient really
     * leaves (or turns the screen off), listening ends and the screen says so on return.
     */
    override fun onStop() {
        if (isChangingConfigurations) viewModel.onSpeechInterrupted() else viewModel.onLeftScreen()
        speechRecognizer?.stop()
        super.onStop()
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        super.onDestroy()
    }

    /** Sets each counter's limit from [VisitInputLimits], so the limits are defined in one place. */
    private fun setCounterLimits() {
        binding.layoutReason.counterMaxLength = VisitInputLimits.REASON_MAX_LENGTH
        binding.layoutDoctor.counterMaxLength = VisitInputLimits.DOCTOR_NAME_MAX_LENGTH
        binding.layoutNewFollowUp.counterMaxLength = VisitInputLimits.ITEM_TEXT_MAX_LENGTH
    }

    /** Creates the recogniser if this phone has a speech service; otherwise the screen hides its controls. */
    private fun createSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        speechRecognizer = VisitSpeechRecognizer(
            this,
            object : VisitSpeechRecognizer.Listener {
                override fun onPartialText(text: String) = viewModel.onSpeechPartial(text)
                override fun onFinalText(text: String) = viewModel.onSpeechFinal(text)
                override fun onSilence() = viewModel.onSpeechSilence()
                override fun onStopped(problem: TranscriptionProblem) = viewModel.onSpeechStopped(problem)
            },
        )
    }

    /** Sends every change the user makes to the ViewModel. */
    private fun listenForInput() {
        binding.inputReason.doAfterTextChanged { viewModel.onReasonChanged(it.toString()) }
        binding.inputDoctor.doAfterTextChanged { viewModel.onDoctorNameChanged(it.toString()) }
        binding.inputTranscript.doAfterTextChanged { viewModel.onTranscriptChanged(it.toString()) }
        binding.inputNotes.doAfterTextChanged { viewModel.onNotesChanged(it.toString()) }
        binding.inputNewFollowUp.doAfterTextChanged { viewModel.onNewFollowUpTextChanged(it.toString()) }
        binding.buttonListen.setOnClickListener { onListenClicked() }
        binding.buttonToggleTranscript.setOnClickListener { viewModel.onTranscriptToggled() }
        binding.buttonTypeInstead.setOnClickListener { onTypeInsteadClicked() }
        binding.inputDate.setOnClickListener { showVisitDatePicker() }
        binding.inputNewFollowUpDue.setOnClickListener { showDueDatePicker() }
        binding.layoutNewFollowUpDue.setEndIconOnClickListener { viewModel.onNewFollowUpDueDateChanged(null) }
        binding.buttonAddFollowUp.setOnClickListener { viewModel.addFollowUp() }
        binding.buttonPlannedYes.setOnClickListener { viewModel.confirmPlannedVisit() }
        binding.buttonPlannedNo.setOnClickListener { viewModel.dismissPlannedVisit() }
        binding.buttonSave.setOnClickListener { viewModel.save() }
    }

    /**
     * Lets the transcript and notes fields scroll their own lines. Without this, the page
     * around them takes every up or down drag, so long text could not be scrolled by touch.
     *
     * The listener returns false, so the field still handles the touch normally (including the
     * tap that places the cursor); that is why lint's warning about clicks does not apply.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun letLongFieldsScrollInsidePage() {
        val scrollInside = View.OnTouchListener { view, _ ->
            if (view.canScrollVertically(SCROLL_UP) || view.canScrollVertically(SCROLL_DOWN)) {
                view.parent.requestDisallowInterceptTouchEvent(true)
            }
            false
        }
        binding.inputTranscript.setOnTouchListener(scrollInside)
        binding.inputNotes.setOnTouchListener(scrollInside)
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: RecordVisitUiState) {
        if (state.isSaved) {
            finish()
            return
        }
        leaveCallback.isEnabled = state.hasUnsavedWork
        val draft = state.draft
        renderPlannedCard(state)
        binding.inputDate.setText(mediumDateText(draft.date))
        binding.inputReason.setTextIfDifferent(draft.reason)
        binding.inputDoctor.setTextIfDifferent(draft.doctorName)
        renderTranscription(state)
        binding.inputNotes.setTextIfDifferent(draft.notes)
        binding.inputNewFollowUp.setTextIfDifferent(draft.newFollowUpText)
        binding.inputNewFollowUpDue.setText(draft.newFollowUpDueDate?.let(::mediumDateText).orEmpty())
        binding.layoutNewFollowUpDue.isEndIconVisible = draft.newFollowUpDueDate != null
        followUpAdapter.submitList(draft.followUps)
        renderErrors(state)
        binding.buttonSave.isEnabled = !state.isSaving
    }

    /**
     * Shows the transcript card, and starts or stops the microphone to match the ViewModel.
     * The screen is kept on while listening, because a screen that turns itself off mid-visit
     * would stop the transcription.
     */
    private fun renderTranscription(state: RecordVisitUiState) {
        val transcription = state.transcription
        val engine = transcription.engine
        // Whisper needs no speech service, so the controls show even when the phone has none.
        binding.textSpeechUnavailable.isVisible = speechRecognizer == null

        val listenLabel = when {
            transcription.isListening -> R.string.record_visit_stop_listening
            else -> R.string.record_visit_start_listening
        }
        binding.buttonListen.setText(listenLabel)
        binding.buttonListen.setIconResource(if (transcription.isListening) R.drawable.ic_stop else R.drawable.ic_mic)

        val status = when {
            transcription.hearsNothing -> getString(R.string.record_visit_hearing_nothing)
            engine == TranscriptionEngine.CHOOSING -> getString(R.string.record_visit_starting)
            transcription.isListening && engine == TranscriptionEngine.WHISPER ->
                getString(R.string.record_visit_listening_whisper)
            transcription.isListening -> getString(R.string.record_visit_listening)
            transcription.isFinishing -> getString(R.string.record_visit_finishing)
            transcription.problem != null -> getString(messageFor(transcription.problem))
            else -> null
        }
        binding.textTranscriptionStatus.isVisible = status != null
        binding.textTranscriptionStatus.text = status

        // The phone's recogniser shows words as they are heard; Whisper writes them down after
        // each pause, so it shows that it is working instead.
        val partial = transcription.partialText
        val progress = when {
            transcription.isListening && transcription.piecesInProgress > 0 ->
                getString(R.string.record_visit_whisper_writing)
            partial.isNotBlank() -> getString(R.string.record_visit_hearing, partial)
            else -> null
        }
        binding.textPartial.isVisible = progress != null
        binding.textPartial.text = progress

        binding.inputTranscript.showGrowingText(state.draft.transcript)
        renderTranscriptSection(state.showTranscript)
        renderRecordingTime(transcription.listeningSince)

        syncMicrophone(transcription.isListening && engine == TranscriptionEngine.ANDROID)
        if (transcription.isListening || transcription.isFinishing) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * Starts or stops the phone's own recogniser so it matches [shouldListen]. Whisper does its
     * own recording in the ViewModel, so this only applies when Whisper is not running.
     */
    private fun syncMicrophone(shouldListen: Boolean) {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            // Neither Whisper nor a speech service: say so instead of seeming to listen.
            if (shouldListen) viewModel.onSpeechStopped(TranscriptionProblem.SERVICE_ERROR)
            return
        }
        if (shouldListen && !recognizer.isRunning) {
            // The permission can be withdrawn in the phone's settings while the screen is in the background.
            if (hasMicrophonePermission()) recognizer.start() else viewModel.onMicrophonePermissionDenied()
        } else if (!shouldListen && recognizer.isRunning) {
            recognizer.stop()
        }
    }

    /** Stop while listening; otherwise ask for the doctor's agreement (once) and the microphone. */
    private fun onListenClicked() {
        val state = viewModel.uiState.value
        when {
            state.transcription.isListening -> viewModel.stopListening()
            !state.draft.doctorAgreedToRecording -> askForDoctorsAgreement()
            else -> startListeningWithPermission()
        }
    }

    /** Reminds the patient to ask the doctor before transcribing, and starts only after they confirm. */
    private fun askForDoctorsAgreement() {
        ConfirmDialogFragment.newInstance(
            requestKey = CONSENT_REQUEST_KEY,
            titleRes = R.string.record_visit_consent_title,
            messageRes = R.string.record_visit_consent_message,
            confirmRes = R.string.record_visit_consent_agree,
        ).showOnce(supportFragmentManager)
    }

    /**
     * On "Doctor agreed", records the agreement and asks for the microphone. Registered in
     * onCreate, so a screen re-created while the dialog is open (rotation, or the app being
     * closed) still hears the answer. A Fragment Result is delivered once and then cleared, and
     * startListening ignores a second call while listening, so recording starts only once.
     */
    private fun listenForDoctorsAgreement() {
        supportFragmentManager.setFragmentResultListener(CONSENT_REQUEST_KEY, this) { _, _ ->
            viewModel.onDoctorAgreedToRecording()
            startListeningWithPermission()
        }
    }

    /** Asks "Leave without saving?"; nothing happens unless the patient picks Leave. */
    private fun askBeforeLeaving() {
        ConfirmDialogFragment.newInstance(
            requestKey = LEAVE_REQUEST_KEY,
            titleRes = R.string.record_visit_leave_title,
            messageRes = R.string.record_visit_leave_message,
            confirmRes = R.string.record_visit_leave_confirm,
            cancelRes = R.string.record_visit_leave_stay,
        ).showOnce(supportFragmentManager)
    }

    /**
     * On Leave, stops listening and closes the screen without saving. Registered in onCreate,
     * like the doctor's agreement, so the answer still arrives if the screen was rotated while
     * the dialog was open.
     */
    private fun listenForLeaveConfirmation() {
        supportFragmentManager.setFragmentResultListener(LEAVE_REQUEST_KEY, this) { _, _ ->
            viewModel.stopListening()
            finish()
        }
    }

    private fun startListeningWithPermission() {
        val missing = buildList {
            if (!hasMicrophonePermission()) add(Manifest.permission.RECORD_AUDIO)
            if (needsLocalNetworkPermission(BuildConfig.WHISPER_BASE_URL)) add(LOCAL_NETWORK_PERMISSION)
        }
        if (missing.isEmpty()) viewModel.startListening() else listeningPermissions.launch(missing.toTypedArray())
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /**
     * Shows why transcription cannot start. When Android will no longer ask (the patient chose
     * "Don't allow" more than once), only the app's settings page can turn the microphone on,
     * so a Settings button is offered.
     */
    private fun onMicrophoneRefused() {
        viewModel.onMicrophonePermissionDenied()
        if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            Snackbar.make(binding.root, R.string.transcription_permission_settings, Snackbar.LENGTH_LONG)
                .setAction(R.string.action_open_settings) { openAppSettings() }
                .show()
        }
    }

    @StringRes
    private fun messageFor(problem: TranscriptionProblem): Int = when (problem) {
        TranscriptionProblem.PERMISSION_DENIED -> R.string.transcription_problem_permission
        TranscriptionProblem.NO_CONNECTION -> R.string.transcription_problem_connection
        TranscriptionProblem.MICROPHONE -> R.string.transcription_problem_microphone
        TranscriptionProblem.LANGUAGE -> R.string.transcription_problem_language
        TranscriptionProblem.SERVICE_ERROR -> R.string.transcription_problem_service
        TranscriptionProblem.TRANSCRIPT_FULL -> R.string.transcription_problem_full
        TranscriptionProblem.LEFT_SCREEN -> R.string.transcription_problem_left_screen
        TranscriptionProblem.WHISPER_UNREACHABLE -> R.string.transcription_problem_whisper
    }

    /**
     * Opens or closes the transcript section. Type instead is only offered while it is closed,
     * since the open section already has the field to type in.
     */
    private fun renderTranscriptSection(isShown: Boolean) {
        binding.layoutTranscriptSection.isVisible = isShown
        binding.buttonTypeInstead.isVisible = !isShown
        binding.buttonToggleTranscript.setText(
            if (isShown) R.string.record_visit_hide_transcript else R.string.record_visit_show_transcript,
        )
        binding.buttonToggleTranscript.setIconResource(
            if (isShown) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
        )
    }

    /**
     * Shows "Recording" and the time since listening started while listening, and hides them
     * otherwise. The Chronometer counts up by itself; it is only told when it started.
     *
     * Its start must be given on SystemClock.elapsedRealtime(), so the time already gone by is
     * worked out with Instant.now(). That matches the ViewModel, whose clock is the phone's clock
     * (AppContainer.clock). After rotation the new screen picks up the same start time, so the
     * count carries on instead of going back to 00:00.
     */
    private fun renderRecordingTime(listeningSince: Instant?) {
        binding.layoutRecording.isVisible = listeningSince != null
        if (listeningSince == shownListeningSince) return
        shownListeningSince = listeningSince
        val chronometer = binding.chronometerRecording
        if (listeningSince == null) {
            chronometer.stop()
            return
        }
        val alreadyGoneBy = Duration.between(listeningSince, Instant.now()).toMillis()
        chronometer.base = SystemClock.elapsedRealtime() - alreadyGoneBy
        chronometer.start()
    }

    /** Opens the transcript and puts the cursor in it with the keyboard up, ready to type or paste. */
    private fun onTypeInsteadClicked() {
        viewModel.onTypeInstead()
        // Posted, so the field is visible (after the state change is drawn) before it takes focus.
        binding.inputTranscript.post {
            binding.inputTranscript.requestFocus()
            WindowCompat.getInsetsController(window, binding.inputTranscript).show(WindowInsetsCompat.Type.ime())
        }
    }

    /**
     * Before an answer: "Is this your visit planned for Nov 22?" with No and Yes. After Yes: that
     * saving will complete it, with a button to undo the choice. Hidden otherwise.
     */
    private fun renderPlannedCard(state: RecordVisitUiState) {
        val linked = state.linkedPlannedVisit
        val shown = linked ?: state.plannedVisit?.takeIf { state.showPlannedPrompt }
        binding.cardPlanned.isVisible = shown != null
        if (shown == null) return

        val date = shortDateText(shown.date)
        binding.textPlannedReason.text = shown.reason
        binding.buttonPlannedYes.isVisible = linked == null
        if (linked == null) {
            binding.textPlannedTitle.text = getString(R.string.record_visit_planned_question, date)
            binding.buttonPlannedNo.setText(R.string.record_visit_planned_no)
        } else {
            binding.textPlannedTitle.text = getString(R.string.record_visit_planned_linked, date)
            binding.buttonPlannedNo.setText(R.string.record_visit_planned_unlink)
        }
    }

    /** Shows an error under each invalid field, and clears the others. */
    private fun renderErrors(state: RecordVisitUiState) {
        val invalid = state.invalidFields
        showError(binding.layoutDate, VisitField.DATE in invalid) { getString(R.string.visit_error_future_date) }
        showError(binding.layoutReason, VisitField.REASON in invalid) {
            reasonErrorMessage(this, state.draft.reason)
        }
        showError(binding.layoutDoctor, VisitField.DOCTOR_NAME in invalid) {
            tooLongMessage(this, VisitInputLimits.DOCTOR_NAME_MAX_LENGTH)
        }
        showError(binding.layoutTranscript, VisitField.TRANSCRIPT in invalid) {
            tooLongMessage(this, VisitInputLimits.TRANSCRIPT_MAX_LENGTH)
        }
        showError(binding.layoutNotes, VisitField.NOTES in invalid) {
            tooLongMessage(this, VisitInputLimits.NOTES_MAX_LENGTH)
        }
        binding.layoutNewFollowUp.error =
            itemTextErrorMessage(this, state.followUpError, R.string.record_visit_error_follow_up)
    }

    /** Shows the text from [message] under [layout] when [isInvalid], and clears it otherwise. */
    private fun showError(layout: TextInputLayout, isInvalid: Boolean, message: () -> String) {
        layout.error = if (isInvalid) message() else null
    }

    /** Days after today are greyed out, since a recorded visit has already happened. */
    private fun showVisitDatePicker() {
        val state = viewModel.uiState.value
        showDatePicker(
            tag = VISIT_DATE_PICKER_TAG,
            titleRes = R.string.visit_field_date,
            selection = state.draft.date,
            today = state.today,
            allowedDays = AllowedDays.UP_TO_TODAY,
            onPicked = viewModel::onDateChanged,
        )
    }

    private fun showDueDatePicker() {
        val state = viewModel.uiState.value
        showDatePicker(
            tag = DUE_DATE_PICKER_TAG,
            titleRes = R.string.record_visit_due_date,
            selection = state.draft.newFollowUpDueDate ?: state.today,
            today = state.today,
            allowedDays = AllowedDays.ANY,
            onPicked = viewModel::onNewFollowUpDueDateChanged,
        )
    }

    companion object {
        /** Names the "Ask your doctor first" dialog: its tag and the key its answer comes back under. */
        const val CONSENT_REQUEST_KEY = "doctor_consent"

        /** Names the "Leave without saving?" dialog: its tag and the key its answer comes back under. */
        const val LEAVE_REQUEST_KEY = "leave_without_saving"

        private const val VISIT_DATE_PICKER_TAG = "visit_date_picker"
        private const val DUE_DATE_PICKER_TAG = "follow_up_due_date_picker"

        /** Direction values for View.canScrollVertically. */
        private const val SCROLL_UP = -1
        private const val SCROLL_DOWN = 1
    }
}
