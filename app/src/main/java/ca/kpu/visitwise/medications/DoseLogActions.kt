package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.repository.DoseChange
import ca.kpu.visitwise.data.repository.DoseChangeType
import ca.kpu.visitwise.data.repository.DoseRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The dose-logging actions that Home and the medication list share, and the last change made,
 * which the screen confirms in a Snackbar with Undo.
 *
 * Each ViewModel creates one with its own viewModelScope, so the writes are cancelled with
 * the ViewModel and the code lives in one place.
 */
class DoseLogActions(
    private val repository: DoseRepository,
    private val scope: CoroutineScope,
) {

    private val _lastChange = MutableStateFlow<DoseChange?>(null)

    /** The change the screen should confirm next, or null once it has been shown. */
    val lastChange: StateFlow<DoseChange?> = _lastChange.asStateFlow()

    /** Logs [dose] as taken now. */
    fun markTaken(dose: TodayDose) {
        record(DoseChangeType.MARKED_TAKEN, dose) {
            repository.markTaken(dose.medication.id, dose.scheduledAt)
        }
    }

    /** Logs [dose] as skipped. */
    fun markSkipped(dose: TodayDose) {
        record(DoseChangeType.MARKED_SKIPPED, dose) {
            repository.markSkipped(dose.medication.id, dose.scheduledAt)
        }
    }

    /** Removes [dose]'s taken or skipped log. Does nothing if the dose has no log. */
    fun clear(dose: TodayDose) {
        val log = dose.log ?: return
        record(DoseChangeType.CLEARED, dose) {
            repository.undo(log)
            log
        }
    }

    /** Reverses [change], for the Snackbar's Undo button. */
    fun undo(change: DoseChange) {
        scope.launch { repository.revert(change) }
    }

    /** Called once the screen has shown [lastChange], so it is not shown again after rotation. */
    fun changeShown() {
        _lastChange.value = null
    }

    /** Runs [write] and then remembers the change so the screen can confirm it. */
    private fun record(type: DoseChangeType, dose: TodayDose, write: suspend () -> DoseLog) {
        scope.launch {
            val log = write()
            _lastChange.value = DoseChange(type, dose.medication.name, log)
        }
    }
}
