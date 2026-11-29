package ca.kpu.visitwise.lock

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL

/**
 * What the unlock prompt may ask for on Android [sdkInt]: a biometric (fingerprint or face) or
 * the phone's own PIN, pattern or password.
 *
 * Strong biometrics are asked for where Android allows them together with the PIN. Android 9
 * and 10 (API 28 and 29) do not allow BIOMETRIC_STRONG with DEVICE_CREDENTIAL, and no version
 * below 11 allows DEVICE_CREDENTIAL alone, so those two get BIOMETRIC_WEAK with the PIN instead
 * (see BiometricPrompt.PromptInfo.Builder.setAllowedAuthenticators). A weak biometric is enough
 * here, because the lock only hides the screens and unlocks no encryption key.
 */
fun appLockAuthenticators(sdkInt: Int): Int =
    if (sdkInt == Build.VERSION_CODES.P || sdkInt == Build.VERSION_CODES.Q) {
        BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    } else {
        BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    }

/** The phone's own screen lock. An interface so tests can stand in for the phone. */
fun interface ScreenLock {

    /**
     * True when the phone has a PIN, pattern or password, so the unlock prompt can work. Without
     * one the app lock cannot be turned on.
     */
    fun isSet(): Boolean
}

/**
 * Asks Android whether the unlock prompt can work on this phone right now.
 *
 * BiometricManager is asked rather than KeyguardManager.isDeviceSecure(), because it checks the
 * exact mix of fingerprint, face and PIN that the prompt will ask for. Every mix includes the
 * PIN, so it answers yes whenever the phone has a screen lock, with or without a fingerprint.
 *
 * @param context The application Context, which is safe to keep.
 */
class DeviceScreenLock(private val context: Context) : ScreenLock {

    override fun isSet(): Boolean =
        BiometricManager.from(context).canAuthenticate(appLockAuthenticators(Build.VERSION.SDK_INT)) ==
            BiometricManager.BIOMETRIC_SUCCESS
}
