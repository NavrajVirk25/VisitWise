package ca.kpu.visitwise.visits

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityRecordVisitBinding

/**
 * Records a doctor's visit and shows a live transcript.
 * Placeholder for now: shows only an empty-state message.
 */
class RecordVisitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecordVisitBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityRecordVisitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.record_visit_title, showUpArrow = true)
    }
}
