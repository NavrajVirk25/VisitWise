package ca.kpu.visitwise.core

import android.app.Dialog
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import ca.kpu.visitwise.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * A yes-or-no confirmation that stays open through rotation and the system closing the app.
 *
 * A plain AlertDialog belongs to one Activity object, so it disappears when that Activity is
 * re-created. A DialogFragment is rebuilt by the FragmentManager from its arguments, which is
 * why everything the dialog needs is stored there and nothing is passed in as a lambda: a lambda
 * would point at the old Activity and could not be saved.
 *
 * Pressing the confirm button sends a Fragment Result under the request key. The Activity listens
 * for that key in onCreate, so a new Activity object starts listening again by itself. Cancel,
 * Back and tapping outside send nothing.
 */
class ConfirmDialogFragment : DialogFragment() {

    /** Builds the dialog from the arguments, on first opening and each time it is restored. */
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val arguments = requireArguments()
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleText(arguments))
            .setMessage(arguments.getInt(ARG_MESSAGE))
            .setNegativeButton(arguments.getInt(ARG_CANCEL), null)
            .setPositiveButton(arguments.getInt(ARG_CONFIRM)) { _, _ -> sendResult(arguments) }
            .create()
    }

    /**
     * Shows this dialog under its request key as the tag. Does nothing if that dialog is already
     * showing, so a fast double tap cannot open two, or if the Activity's state has been saved,
     * because showing a fragment after that point would crash.
     *
     * showNow rather than show: show only queues the dialog, so a second call straight after
     * would not find it yet.
     */
    fun showOnce(fragmentManager: FragmentManager) {
        val tag = requireArguments().getString(ARG_REQUEST_KEY)
        if (fragmentManager.isStateSaved || fragmentManager.findFragmentByTag(tag) != null) return
        showNow(fragmentManager, tag)
    }

    /** The title, with the title argument filled in when there is one. */
    private fun titleText(arguments: Bundle): String {
        val titleRes = arguments.getInt(ARG_TITLE)
        val titleArgument = arguments.getString(ARG_TITLE_ARGUMENT) ?: return getString(titleRes)
        return getString(titleRes, titleArgument)
    }

    /** Tells the listener the user confirmed, passing the payload back if there is one. */
    private fun sendResult(arguments: Bundle) {
        val result = Bundle()
        if (arguments.containsKey(ARG_PAYLOAD)) {
            result.putLong(RESULT_PAYLOAD, arguments.getLong(ARG_PAYLOAD))
        }
        val requestKey = requireNotNull(arguments.getString(ARG_REQUEST_KEY))
        parentFragmentManager.setFragmentResult(requestKey, result)
    }

    companion object {
        private const val ARG_REQUEST_KEY = "request_key"
        private const val ARG_TITLE = "title"
        private const val ARG_TITLE_ARGUMENT = "title_argument"
        private const val ARG_MESSAGE = "message"
        private const val ARG_CONFIRM = "confirm"
        private const val ARG_CANCEL = "cancel"
        private const val ARG_PAYLOAD = "payload"

        /** Result key holding the payload that was passed to [newInstance]. */
        private const val RESULT_PAYLOAD = "payload"

        /**
         * Creates a dialog that is not showing yet; call [showOnce] to show it.
         *
         * @param requestKey Names this dialog: its tag, and the key its result is sent under.
         * @param titleArgument Fills the %1$s in [titleRes], such as a medication's name. Null
         * when the title has no placeholder.
         * @param payload What the confirmation is about, such as a medication's ID. It is handed
         * back unchanged, so the listener still knows after the Activity has been re-created.
         * @param cancelRes The button that closes the dialog without doing anything; "Cancel"
         * unless a clearer word fits, such as "Stay".
         */
        fun newInstance(
            requestKey: String,
            @StringRes titleRes: Int,
            @StringRes messageRes: Int,
            @StringRes confirmRes: Int,
            titleArgument: String? = null,
            payload: Long? = null,
            @StringRes cancelRes: Int = R.string.action_cancel,
        ): ConfirmDialogFragment = ConfirmDialogFragment().apply {
            arguments = Bundle().apply {
                putString(ARG_REQUEST_KEY, requestKey)
                putInt(ARG_TITLE, titleRes)
                putString(ARG_TITLE_ARGUMENT, titleArgument)
                putInt(ARG_MESSAGE, messageRes)
                putInt(ARG_CONFIRM, confirmRes)
                putInt(ARG_CANCEL, cancelRes)
                payload?.let { putLong(ARG_PAYLOAD, it) }
            }
        }

        /** Reads the payload from a [result], or null if the dialog was given none. */
        fun payloadFrom(result: Bundle): Long? =
            if (result.containsKey(RESULT_PAYLOAD)) result.getLong(RESULT_PAYLOAD) else null
    }
}
