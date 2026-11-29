package ca.kpu.visitwise.lock

import android.os.Build
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Checks that the unlock prompt only asks for a mix of fingerprint, face and PIN that each
 * Android version allows; any other mix would crash when the prompt is built.
 */
class AppLockAuthenticatorsTest {

    @Test
    fun android8_usesStrongBiometricOrPin() {
        assertEquals(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, appLockAuthenticators(Build.VERSION_CODES.O))
    }

    @Test
    fun android9and10_useWeakBiometricOrPin() {
        assertEquals(BIOMETRIC_WEAK or DEVICE_CREDENTIAL, appLockAuthenticators(Build.VERSION_CODES.P))
        assertEquals(BIOMETRIC_WEAK or DEVICE_CREDENTIAL, appLockAuthenticators(Build.VERSION_CODES.Q))
    }

    @Test
    fun android11AndNewer_useStrongBiometricOrPin() {
        assertEquals(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, appLockAuthenticators(Build.VERSION_CODES.R))
        assertEquals(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, appLockAuthenticators(Build.VERSION_CODES.TIRAMISU))
    }
}
