package ca.kpu.visitwise.lock

import android.os.Build
import android.os.Bundle
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import ca.kpu.visitwise.R
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.databinding.ActivityLockBinding

/**
 * The lock screen. [AppLock] opens it over whichever screen is showing when the app locks, and
 * it closes once the patient unlocks with their fingerprint, face or the phone's PIN.
 *
 * Cancelling the prompt leaves this screen up with an Unlock button, so the app stays hidden.
 * Back sends the app to the background instead of revealing the screen below.
 *
 * It has no ViewModel: the only state, whether the app is locked, belongs to [AppLock] for the
 * whole app. BiometricPrompt keeps itself on screen across a rotation.
 */
class LockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLockBinding

    private lateinit var prompt: BiometricPrompt

    private val appLock: AppLock get() = (application as VisitWiseApp).container.appLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityLockBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Made in onCreate every time, so a prompt left open across a rotation reports back here.
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), PromptCallback())
        binding.buttonUnlock.setOnClickListener { askToUnlock() }
        onBackPressedDispatcher.addCallback(this) { moveTaskToBack(true) }
        // Only on first opening. After a rotation the prompt is still up, and after a cancel the
        // patient taps Unlock when ready rather than being asked again and again.
        if (savedInstanceState == null) askToUnlock()
    }

    override fun onStart() {
        super.onStart()
        // AppLock may have unlocked while this screen was away, if the phone's screen lock
        // was removed.
        if (!appLock.isLocked) finish()
    }

    /** Shows the system prompt for a fingerprint, face or the phone's PIN, pattern or password. */
    private fun askToUnlock() {
        binding.textLockError.isVisible = false
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.lock_prompt_title))
            .setSubtitle(getString(R.string.lock_prompt_subtitle))
            .setAllowedAuthenticators(appLockAuthenticators(Build.VERSION.SDK_INT))
            .build()
        prompt.authenticate(promptInfo)
    }

    /** Hears how the prompt ended. A wrong finger is handled by the prompt itself. */
    private inner class PromptCallback : BiometricPrompt.AuthenticationCallback() {

        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            appLock.unlock()
            finish()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            // The patient closed the prompt, or it closed because the app left the screen: the
            // Unlock button is there to try again, so there is nothing to explain.
            if (errorCode in QUIET_ERRORS) return
            // Android's own words, for example "Too many attempts. Try again later."
            binding.textLockError.text = errString
            binding.textLockError.isVisible = true
        }
    }

    private companion object {
        /** Errors that mean the prompt was closed rather than that something went wrong. */
        val QUIET_ERRORS = setOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED,
        )
    }
}
