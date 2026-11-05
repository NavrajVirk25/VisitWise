package ca.kpu.visitwise.home

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Menu
import android.view.MenuItem
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityHomeBinding
import ca.kpu.visitwise.databinding.ItemHomeTileBinding
import ca.kpu.visitwise.medications.AddMedicationActivity
import ca.kpu.visitwise.medications.MedicationsActivity
import ca.kpu.visitwise.settings.SettingsActivity
import ca.kpu.visitwise.tracking.HealthLogActivity
import ca.kpu.visitwise.tracking.PrepareVisitActivity
import ca.kpu.visitwise.visits.RecordVisitActivity
import ca.kpu.visitwise.visits.VisitSummaryActivity
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Launcher screen. Greets the user, shows today's medications and the next visit,
 * and links to every other screen.
 */
class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.app_name, showUpArrow = false)
        showBrandTitle()
        markHeadings()
        setUpActions()
        setUpTiles()
    }

    override fun onStart() {
        super.onStart()
        // Refreshed on every return to this screen, not just onCreate, so the date and
        // greeting are still right if the app was left open past noon or midnight.
        showHeader()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_home, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_settings -> {
                openScreen(SettingsActivity::class.java)
                true
            }
            else -> super.onOptionsItemSelected(item)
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
        binding.textGreeting.setText(greetingFor(LocalTime.now().hour))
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
