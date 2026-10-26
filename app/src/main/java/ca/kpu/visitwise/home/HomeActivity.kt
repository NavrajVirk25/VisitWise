package ca.kpu.visitwise.home

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityHomeBinding
import ca.kpu.visitwise.databinding.ItemHomeTileBinding
import ca.kpu.visitwise.medications.MedicationsActivity
import ca.kpu.visitwise.settings.SettingsActivity
import ca.kpu.visitwise.tracking.HealthLogActivity
import ca.kpu.visitwise.tracking.PrepareVisitActivity
import ca.kpu.visitwise.visits.RecordVisitActivity
import ca.kpu.visitwise.visits.VisitSummaryActivity
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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
        setUpActions()
        setUpTiles()
    }

    override fun onStart() {
        super.onStart()
        // Refreshed on every return to this screen, not just onCreate, so the date and
        // greeting are still right if the app was left open past noon or midnight.
        showHeader()
    }

    /** Shows today's date in the user's own format and the greeting for this hour. */
    private fun showHeader() {
        binding.textDate.text = LocalDate.now()
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        binding.textGreeting.setText(greetingFor(LocalTime.now().hour))
    }

    /** Connects the buttons and cards above the shortcut grid to their screens. */
    private fun setUpActions() {
        binding.buttonAddMedication.setOnClickListener { openScreen(MedicationsActivity::class.java) }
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
        bindTile(
            binding.tileNextVisit,
            R.string.home_next_visit,
            R.drawable.ic_assignment,
            PrepareVisitActivity::class.java,
        )
        bindTile(
            binding.tileSettings,
            R.string.settings_title,
            R.drawable.ic_settings,
            SettingsActivity::class.java,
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

    /** The one place this screen starts another Activity. */
    private fun openScreen(destination: Class<out Activity>) {
        startActivity(Intent(this, destination))
    }
}
