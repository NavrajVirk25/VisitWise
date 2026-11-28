package ca.kpu.visitwise.home

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.MainTab
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpBottomNavigation
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.data.local.MEDICATION_NAME_SEPARATOR
import ca.kpu.visitwise.data.repository.DoseChange
import ca.kpu.visitwise.databinding.ActivityHomeBinding
import ca.kpu.visitwise.databinding.ItemHomeTileBinding
import ca.kpu.visitwise.medications.AddMedicationActivity
import ca.kpu.visitwise.medications.DoseState
import ca.kpu.visitwise.medications.MedicationFormatter
import ca.kpu.visitwise.medications.MedicationsActivity
import ca.kpu.visitwise.medications.TodayDose
import ca.kpu.visitwise.medications.readableIngredientName
import ca.kpu.visitwise.medications.showDoseChangeSnackbar
import ca.kpu.visitwise.nearby.NearbyCareActivity
import ca.kpu.visitwise.tracking.HealthLogActivity
import ca.kpu.visitwise.tracking.PrepareVisitActivity
import ca.kpu.visitwise.visits.RecordVisitActivity
import ca.kpu.visitwise.visits.VisitSummaryActivity
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Launcher screen. Greets the user, shows today's doses, refill alerts and the next visit,
 * and links to every other screen.
 */
class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding

    private val viewModel: HomeViewModel by viewModels { HomeViewModel.Factory }

    private lateinit var formatter: MedicationFormatter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.app_name, showUpArrow = false)
        setUpBottomNavigation(binding.bottomNav.root, MainTab.HOME, binding.scrollContent)
        showBrandTitle()
        markHeadings()
        formatter = MedicationFormatter(this)
        setUpActions()
        setUpTiles()
        observeState()
    }

    override fun onStart() {
        super.onStart()
        // Refreshed on every return to this screen, not just onCreate, so the date and
        // greeting are still right if the app was left open past noon or midnight.
        showHeader()
    }

    /**
     * Replaces the plain toolbar title with the brand mark and app name.
     * The title set by setUpToolbar is kept, only hidden, so screen readers still
     * know the screen's name.
     */
    private fun showBrandTitle() {
        supportActionBar?.apply {
            setDisplayShowTitleEnabled(false)
            setCustomView(R.layout.view_home_title)
            setDisplayShowCustomEnabled(true)
        }
    }

    /** Marks the greeting and the Today title as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textGreeting, true)
        ViewCompat.setAccessibilityHeading(binding.textTodayTitle, true)
    }

    /** Shows today's date (weekday, month, day; no year) and the greeting for this hour. */
    private fun showHeader() {
        binding.textDate.text = LocalDate.now().format(dateWithoutYearFormatter())
        renderGreeting(viewModel.uiState.value.firstName)
    }

    /** "Good evening, Jordan", or just "Good evening" when no first name is set. */
    private fun renderGreeting(firstName: String?) {
        val greeting = getString(greetingFor(LocalTime.now().hour))
        binding.textGreeting.text = if (firstName == null) {
            greeting
        } else {
            getString(R.string.home_greeting_with_name, greeting, firstName)
        }
    }

    /**
     * Builds a formatter for the date without the year, in the device's language.
     *
     * getBestDateTimePattern picks the right order and punctuation for the locale, for
     * example "Sunday, October 25" in the US and "Sunday 25 October" in the UK.
     */
    private fun dateWithoutYearFormatter(): DateTimeFormatter {
        val locale = Locale.getDefault()
        val pattern = DateFormat.getBestDateTimePattern(locale, DATE_WITHOUT_YEAR_SKELETON)
        return DateTimeFormatter.ofPattern(pattern, locale)
    }

    /** Connects the buttons and cards above the shortcut grid to their screens. */
    private fun setUpActions() {
        binding.buttonAddMedication.setOnClickListener { openAddMedication() }
        binding.cardNextVisit.setOnClickListener { openScreen(PrepareVisitActivity::class.java) }
        binding.buttonRecordVisit.setOnClickListener { openScreen(RecordVisitActivity::class.java) }
    }

    /** Redraws everything below the date each time the state changes, while visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: HomeUiState) {
        renderGreeting(state.firstName)
        // Both stay hidden while loading, so the empty state never flashes before the data.
        binding.layoutTodayEmpty.isVisible = !state.isLoading && state.hasNoMedications
        binding.layoutTodayDoses.isVisible = !state.isLoading && !state.hasNoMedications
        renderProgress(state)
        renderNextDose(state.nextDose)
        renderDosesDone(state)
        renderAlerts(state)
        renderNextVisit(state)
        state.lastChange?.let(::confirmDoseChange)
    }

    /** "Nov 22 · 3 questions ready", "Nov 22 · No questions yet", or "No visit planned". */
    private fun renderNextVisit(state: HomeUiState) {
        val date = state.nextVisitDate
        if (date == null) {
            binding.textNextVisit.setText(R.string.home_no_visit_planned)
            return
        }
        val count = state.readyQuestionCount
        val questions = if (count == 0) {
            getString(R.string.home_no_questions_yet)
        } else {
            resources.getQuantityString(R.plurals.home_questions_ready, count, count)
        }
        binding.textNextVisit.text = getString(R.string.home_next_visit_summary, shortDateText(date), questions)
    }

    /** "2 of 3 doses taken" and "Adherence this week: 86%"; each is hidden when it has nothing to say. */
    private fun renderProgress(state: HomeUiState) {
        binding.textDosesProgress.isVisible = state.totalTodayCount > 0
        binding.textDosesProgress.text = resources.getQuantityString(
            R.plurals.home_doses_taken,
            state.totalTodayCount,
            state.takenTodayCount,
            state.totalTodayCount,
        )
        val adherence = state.weeklyAdherencePercent
        binding.textAdherence.isVisible = adherence != null
        if (adherence != null) {
            binding.textAdherence.text = getString(R.string.home_adherence_week, adherence)
        }
    }

    /**
     * Shows the next dose to log with its Mark taken and Skip buttons. A missed dose gets the
     * warning icon and colour and says "Missed" in its text, so colour is never the only sign.
     */
    private fun renderNextDose(dose: TodayDose?) {
        binding.layoutNextDose.isVisible = dose != null
        if (dose == null) return

        renderNextDoseTime(dose)
        binding.textNextDoseName.text = formatter.title(dose.medication)
        binding.textNextDoseAmount.text = formatter.doseAmount(dose.medication)
        binding.buttonMarkTaken.setOnClickListener { viewModel.markTaken(dose) }
        binding.buttonSkip.setOnClickListener { viewModel.markSkipped(dose) }
    }

    /**
     * "Next dose at 8:00 PM" or "Due now (8:00 PM)" with a clock icon, or "Missed dose at
     * 8:00 AM" with a warning icon in the warning colour. Both colours are set each time,
     * because the row may have shown another state before.
     */
    private fun renderNextDoseTime(dose: TodayDose) {
        val time = formatter.doseTime(dose.scheduledAt)
        val textView = binding.textNextDoseTime
        if (dose.state == DoseState.MISSED) {
            val warningColor = ContextCompat.getColor(this, R.color.on_warning)
            textView.text = getString(R.string.home_missed_dose_at, time)
            textView.setTextColor(warningColor)
            binding.imageNextDose.setImageResource(R.drawable.ic_warning)
            ImageViewCompat.setImageTintList(binding.imageNextDose, ColorStateList.valueOf(warningColor))
        } else {
            val textRes = if (dose.state == DoseState.DUE) {
                R.string.home_due_now_at
            } else {
                R.string.home_next_dose_at
            }
            textView.text = getString(textRes, time)
            textView.setTextColor(MaterialColors.getColor(textView, MaterialR.attr.colorOnSurface))
            binding.imageNextDose.setImageResource(R.drawable.ic_schedule)
            val primaryColor = MaterialColors.getColor(textView, AppCompatR.attr.colorPrimary)
            ImageViewCompat.setImageTintList(binding.imageNextDose, ColorStateList.valueOf(primaryColor))
        }
    }

    /** "All of today's doses are logged", or "No doses scheduled today" when there were none. */
    private fun renderDosesDone(state: HomeUiState) {
        val noDosesToday = state.totalTodayCount == 0
        binding.layoutDosesDone.isVisible = state.allDosesLogged || noDosesToday
        binding.imageDosesDone.isVisible = state.allDosesLogged
        binding.textDosesDone.setText(
            if (noDosesToday) R.string.home_no_doses_today else R.string.home_all_doses_logged,
        )
    }

    /**
     * Lists each alert in the strip, or hides it: allergy matches first, since they matter most,
     * then doubled ingredients, then refills.
     */
    private fun renderAlerts(state: HomeUiState) {
        val warnings = state.medicineWarnings
        val lines = warnings.allergies.map { match ->
            getString(
                R.string.home_alert_allergy,
                match.medicationName,
                readableIngredientName(match.ingredient),
                match.allergy,
            )
        } + warnings.duplicates.map { duplicate ->
            val ingredient = readableIngredientName(duplicate.baseName)
            val medicines = duplicate.medicationNames.split(MEDICATION_NAME_SEPARATOR)
                .joinToString(getString(R.string.list_and))
            getString(R.string.home_alert_duplicate, ingredient, medicines, ingredient.lowercase())
        } + state.refillAlerts.map { alert ->
            getString(R.string.home_alert_refill, alert.medicationName, formatter.shortDate(alert.refillDate))
        }
        binding.cardAlert.isVisible = lines.isNotEmpty()
        // A blank line between alerts keeps the longer safety messages apart.
        binding.textAlert.text = lines.joinToString(separator = "\n\n")
    }

    /** Confirms a dose change with an Undo button, then tells the ViewModel it was shown. */
    private fun confirmDoseChange(change: DoseChange) {
        showDoseChangeSnackbar(binding.root, change, anchor = null, onUndo = viewModel::undo)
        viewModel.changeShown()
    }

    private fun setUpTiles() {
        bindTile(
            binding.tileVisitSummaries,
            R.string.home_tile_visit_summaries,
            R.drawable.ic_description,
            VisitSummaryActivity::class.java,
        )
        bindTile(
            binding.tileMedications,
            R.string.medications_title,
            R.drawable.ic_medication,
            MedicationsActivity::class.java,
        )
        bindTile(
            binding.tileHealthLog,
            R.string.health_log_title,
            R.drawable.ic_show_chart,
            HealthLogActivity::class.java,
        )
        bindTile(
            binding.tileNearby,
            R.string.home_tile_nearby,
            R.drawable.ic_local_hospital,
            NearbyCareActivity::class.java,
        )
    }

    /** Fills one shortcut tile with its label and icon, and makes a tap open [destination]. */
    private fun bindTile(
        tile: ItemHomeTileBinding,
        @StringRes labelRes: Int,
        @DrawableRes iconRes: Int,
        destination: Class<out Activity>,
    ) {
        tile.textLabel.setText(labelRes)
        tile.imageIcon.setImageResource(iconRes)
        tile.root.setOnClickListener { openScreen(destination) }
    }

    /** Starts [destination] on top of this screen. */
    private fun openScreen(destination: Class<out Activity>) {
        startActivity(Intent(this, destination))
    }

    /**
     * Opens the add-medication form with the medication list underneath it, so saving (or
     * pressing back or up) lands on the list, which shows the new medication.
     */
    private fun openAddMedication() {
        startActivities(
            arrayOf(
                Intent(this, MedicationsActivity::class.java),
                Intent(this, AddMedicationActivity::class.java),
            )
        )
    }

    private companion object {
        /** Which date fields to show: full weekday, full month name and day number. */
        const val DATE_WITHOUT_YEAR_SKELETON = "EEEEMMMMd"
    }
}
