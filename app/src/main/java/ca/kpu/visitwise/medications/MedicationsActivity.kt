package ca.kpu.visitwise.medications

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityMedicationsBinding

/**
 * Lists the user's medications, with ingredient checks and dose tracking.
 * Placeholder for now: shows only an empty-state message.
 */
class MedicationsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMedicationsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityMedicationsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.medications_title, showUpArrow = true)
    }
}
