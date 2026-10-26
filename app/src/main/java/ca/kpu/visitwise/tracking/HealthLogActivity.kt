package ca.kpu.visitwise.tracking

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityHealthLogBinding

/**
 * Lets the user log symptoms and see trends over time.
 * Placeholder for now: shows only an empty-state message.
 */
class HealthLogActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHealthLogBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityHealthLogBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.health_log_title, showUpArrow = true)
    }
}
