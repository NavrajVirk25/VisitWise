package ca.kpu.visitwise.tracking

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityPrepareVisitBinding

/**
 * Helps the user prepare questions and notes for their next visit.
 * Placeholder for now: shows only an empty-state message.
 */
class PrepareVisitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrepareVisitBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityPrepareVisitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.prepare_visit_title, showUpArrow = true)
    }
}
