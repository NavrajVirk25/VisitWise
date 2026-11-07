package ca.kpu.visitwise.core

import androidx.annotation.StringRes
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.remote.NetworkError

/** A short sentence telling the patient what went wrong with an online lookup. */
@StringRes
fun networkErrorText(error: NetworkError): Int = when (error) {
    NetworkError.NO_CONNECTION -> R.string.network_error_no_connection
    NetworkError.TIMEOUT -> R.string.network_error_timeout
    NetworkError.SECURE_CONNECTION -> R.string.network_error_secure
    NetworkError.SERVICE_DOWN -> R.string.network_error_service_down
    NetworkError.UNEXPECTED -> R.string.network_error_unexpected
}
