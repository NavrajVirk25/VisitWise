package ca.kpu.visitwise.visits

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityVisitSummaryBinding

/**
 * Shows the AI's plain-language summary of a visit.
 * Placeholder for now: shows only an empty-state message.
 */
class VisitSummaryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVisitSummaryBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityVisitSummaryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.visit_summary_title, showUpArrow = true)
    }
}
