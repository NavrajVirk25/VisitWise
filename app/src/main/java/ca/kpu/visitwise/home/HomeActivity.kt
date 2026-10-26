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
import ca.kpu.visitwise.databinding.ItemHomeCardBinding
import ca.kpu.visitwise.medications.MedicationsActivity
import ca.kpu.visitwise.settings.SettingsActivity
import ca.kpu.visitwise.tracking.HealthLogActivity
import ca.kpu.visitwise.tracking.PrepareVisitActivity
import ca.kpu.visitwise.visits.RecordVisitActivity
import ca.kpu.visitwise.visits.VisitSummaryActivity

/**
 * Launcher screen. Shows one card for each of the app's six feature screens.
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
        setUpCards()
    }

    private fun setUpCards() {
        bindCard(
            binding.cardRecordVisit,
            R.string.record_visit_title,
            R.string.record_visit_description,
            R.drawable.ic_mic,
            RecordVisitActivity::class.java,
        )
        bindCard(
            binding.cardVisitSummary,
            R.string.visit_summary_title,
            R.string.visit_summary_description,
            R.drawable.ic_description,
            VisitSummaryActivity::class.java,
        )
        bindCard(
            binding.cardMedications,
            R.string.medications_title,
            R.string.medications_description,
            R.drawable.ic_medication,
            MedicationsActivity::class.java,
        )
        bindCard(
            binding.cardHealthLog,
            R.string.health_log_title,
            R.string.health_log_description,
            R.drawable.ic_show_chart,
            HealthLogActivity::class.java,
        )
        bindCard(
            binding.cardPrepareVisit,
            R.string.prepare_visit_title,
            R.string.prepare_visit_description,
            R.drawable.ic_assignment,
            PrepareVisitActivity::class.java,
        )
        bindCard(
            binding.cardSettings,
            R.string.settings_title,
            R.string.settings_description,
            R.drawable.ic_settings,
            SettingsActivity::class.java,
        )
    }

    /** Fills one home card with its text and icon, and makes a tap open [destination]. */
    private fun bindCard(
        card: ItemHomeCardBinding,
        @StringRes titleRes: Int,
        @StringRes descriptionRes: Int,
        @DrawableRes iconRes: Int,
        destination: Class<out Activity>,
    ) {
        card.textTitle.setText(titleRes)
        card.textDescription.setText(descriptionRes)
        card.imageIcon.setImageResource(iconRes)
        card.root.setOnClickListener { openScreen(destination) }
    }

    private fun openScreen(destination: Class<out Activity>) {
        startActivity(Intent(this, destination))
    }
}
