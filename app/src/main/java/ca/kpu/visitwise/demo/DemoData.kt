package ca.kpu.visitwise.demo

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.MedicationIngredient
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.medications.DoseUnit
import ca.kpu.visitwise.medications.baseIngredientName
import ca.kpu.visitwise.medications.isPastDue
import ca.kpu.visitwise.medications.scheduledDosesFor
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Row ID of NORVASC. Fixed so the dose logs can point at it before anything is saved. */
private const val NORVASC_ID = 1L

/** Row ID of NIGHTTIME COLD & FLU. */
private const val COLD_AND_FLU_ID = 2L

/** Row ID of TYLENOL EXTRA STRENGTH. */
private const val TYLENOL_ID = 3L

/** Row ID of the completed visit. */
private const val COMPLETED_VISIT_ID = 1L

/** Row ID of the planned visit. */
private const val PLANNED_VISIT_ID = 2L

/** NORVASC was started at the completed visit, this many days ago. */
private const val VISIT_DAYS_AGO = 21L

/** TYLENOL was started this many days ago. */
private const val TYLENOL_DAYS_AGO = 7L

/** NIGHTTIME COLD & FLU was started this many days ago. */
private const val COLD_AND_FLU_DAYS_AGO = 5L

/** The pattern of taken, skipped and missed doses covers this many days, ending yesterday. */
private const val DOSE_LOG_DAYS = 14L

/** The planned visit is this many days from today: 4 weeks after the completed visit. */
private const val PLANNED_VISIT_DAYS_AHEAD = 7L

/**
 * NORVASC tablets on hand. One a day lasts 7 days, the most that still shows the refill alert
 * (see needsRefillSoon). TYLENOL's 30 tablets at 4 a day also last 7 days, so it gets one too.
 */
private const val NORVASC_TABLETS_ON_HAND = 7.0

private const val TYLENOL_TABLETS_ON_HAND = 30.0

/** 2 tablets a night last 8 days, one day too long for the refill alert. */
private const val COLD_AND_FLU_TABLETS_ON_HAND = 16.0

/**
 * Every 7th dose is missed and every 23rd is skipped, counting from the oldest. Of the 33 doses
 * before today that is 4 missed and 1 skipped, so 28 are taken: 85%. These intervals also spread
 * the five across all three medications, so none looks far worse than the others on the
 * medication list.
 */
private const val MISSED_DOSE_INTERVAL = 7

private const val SKIPPED_DOSE_INTERVAL = 23

/** A taken dose is logged this long after it was due. */
private val TAKEN_DELAY: Duration = Duration.ofMinutes(5)

private val MORNING_DOSE: LocalTime = LocalTime.of(8, 0)

private val EVENING_DOSE: LocalTime = LocalTime.of(20, 0)

private val NIGHT_DOSE: LocalTime = LocalTime.of(21, 0)

/** When the morning readings are taken. */
private val READING_TIME: LocalTime = LocalTime.of(7, 30)

/** When the visit was written down, and when the next one was planned. */
private val VISIT_RECORDED_TIME: LocalTime = LocalTime.of(16, 0)

/** One blood pressure reading a day, oldest first, ending yesterday. */
private val BLOOD_PRESSURE_READINGS: List<Pair<Double, Double>> = listOf(
    148.0 to 92.0,
    147.0 to 91.0,
    146.0 to 91.0,
    145.0 to 90.0,
    143.0 to 90.0,
    142.0 to 89.0,
    141.0 to 88.0,
    139.0 to 88.0,
    138.0 to 87.0,
    137.0 to 86.0,
    135.0 to 86.0,
    134.0 to 85.0,
    133.0 to 84.0,
    132.0 to 84.0,
)

/** One heart rate reading every second day, oldest first. */
private val HEART_RATE_READINGS: List<Double> = listOf(74.0, 71.0, 73.0, 72.0, 70.0, 73.0, 72.0)

/** One weight every second day, oldest first. */
private val WEIGHT_READINGS_KG: List<Double> = listOf(78.0, 77.9, 77.8, 77.6, 77.5, 77.3, 77.2)

/** Days between heart rate readings, and between weights. */
private const val READING_INTERVAL_DAYS = 2L

private const val GLUCOSE_DAYS_AGO = 5L

private const val GLUCOSE_MMOL_L = 6.1

private const val SYMPTOM_TEXT = "right knee pain"

private const val SYMPTOM_FIRST_DAYS_AGO = 12L

private const val SYMPTOM_FIRST_SEVERITY = 6

private const val SYMPTOM_LATER_DAYS_AGO = 3L

private const val SYMPTOM_LATER_SEVERITY = 4

private const val COMPLETED_VISIT_REASON = "High blood pressure and knee pain"

private const val COMPLETED_VISIT_DOCTOR = "Dr. Morgan"

/** Written as the patient's own notes. */
private const val COMPLETED_VISIT_NOTES =
    "BP was 148/92 at the clinic (high blood pressure). Started amlodipine 5 mg, one tablet every " +
        "morning. Watch for swollen ankles and tell the doctor. Right knee sore for a month, " +
        "probably mild arthritis: acetaminophen when needed. Check my cold medicine label, it may " +
        "also have acetaminophen. Told the doctor I'm allergic to penicillin. Check BP every " +
        "morning and write it down. Blood test before next visit. Come back in 4 weeks with my " +
        "readings."

/**
 * The visit's transcript: the team's fictional test script (no real patient). It is kept in the
 * older format, one line per turn starting with "Doctor:" or "Patient:", which recording wrote
 * before it stopped asking who is speaking, so the demo also checks that the AI summary still
 * handles labelled transcripts. It contains everything the features are tested with: names for
 * the privacy scrub, medicines for the summary, and the pauses' sentence breaks.
 */
private val COMPLETED_VISIT_TRANSCRIPT = listOf(
    "Doctor: Hi Jordan, I'm Dr. Morgan. What brings you in today?",
    "Patient: My blood pressure was high at the pharmacy last week. And my right knee has been sore for about a month.",
    "Doctor: Okay. Let me check your blood pressure first. It's 148 over 92. That's higher than we'd like.",
    "Patient: Is that serious?",
    "Doctor: It's called high blood pressure, or hypertension. It's common, and we can treat it. I'm starting you " +
        "on amlodipine, 5 milligrams. Take one tablet every morning.",
    "Patient: Okay. Any side effects?",
    "Doctor: Some people get swollen ankles. If that happens, let me know.",
    "Patient: And the knee?",
    "Doctor: It sounds like mild arthritis. You can take acetaminophen for the pain when you need it.",
    "Patient: I already take a cold medicine at night. Is that okay?",
    "Doctor: Check the label. Many cold medicines also contain acetaminophen, so you could take too much.",
    "Patient: I'll check. Oh, and I'm allergic to penicillin.",
    "Doctor: Good to know, I'll note that. Please check your blood pressure at home every morning and write it " +
        "down. And get a blood test before your next visit.",
    "Patient: When should I come back?",
    "Doctor: In four weeks. Bring your blood pressure readings.",
    "Patient: Thank you, doctor.",
).joinToString("\n")

private const val PLANNED_VISIT_REASON = "Blood pressure follow-up"

private const val FOLLOW_UP_DONE = "Check blood pressure every morning"

private const val FOLLOW_UP_OPEN = "Blood test before next visit"

private val PLANNED_VISIT_QUESTIONS: List<String> = listOf(
    "Is my blood pressure now in a good range?",
    "Can I keep taking Tylenol for my knee?",
    "When should I get the blood test?",
)

/** A medication with its active ingredients, saved together. */
data class DemoMedication(
    val medication: Medication,
    val ingredients: List<MedicationIngredient>,
)

/**
 * Everything the demo patient has, ready to save. Used to show the app with realistic data.
 *
 * @property visits Each visit with its follow-ups or questions.
 */
data class DemoData(
    val profile: Profile,
    val medications: List<DemoMedication>,
    val doseLogs: List<DoseLog>,
    val healthEntries: List<HealthEntry>,
    val visits: List<VisitWithItems>,
)

/**
 * Builds a fictional patient, with every date relative to [clock]'s now and read in its time
 * zone. There is no randomness, so the same clock always gives the same data.
 *
 * Readings are dated yesterday or earlier, and today's dose logs only cover doses already past
 * their grace period, so nothing can be in the future, whatever the time of day.
 */
fun buildDemoData(clock: Clock): DemoData {
    val today = LocalDate.now(clock)
    val zone = clock.zone
    val medications = demoMedications(today, zone)
    return DemoData(
        profile = Profile(
            firstName = "Jordan",
            birthYear = 1985,
            heightCm = 175,
            allergies = sortedSetOf(String.CASE_INSENSITIVE_ORDER, "Penicillin"),
        ),
        medications = medications,
        doseLogs = demoDoseLogs(medications.map { it.medication }, clock.instant(), zone),
        healthEntries = demoHealthEntries(today, zone),
        visits = listOf(completedVisit(today, zone), plannedVisit(today, zone)),
    )
}

private fun demoMedications(today: LocalDate, zone: ZoneId): List<DemoMedication> {
    val tylenolStart = today.minusDays(TYLENOL_DAYS_AGO)
    val coldAndFluStart = today.minusDays(COLD_AND_FLU_DAYS_AGO)
    return listOf(
        demoMedication(
            id = NORVASC_ID,
            name = "NORVASC",
            strength = "5 mg",
            ingredients = listOf("AMLODIPINE (AMLODIPINE BESYLATE)" to "5 MG"),
            doseAmount = 1.0,
            doseTimes = listOf(MORNING_DOSE),
            quantityOnHand = NORVASC_TABLETS_ON_HAND,
            startDate = today.minusDays(VISIT_DAYS_AGO),
            // Added to the app when the logs start, not on the start date. Doses before createdAt
            // are ignored, but later ones without a log count as missed, so an earlier createdAt
            // would lower the "since your last visit" adherence for days the demo has no logs for.
            createdAt = startOfDay(today.minusDays(DOSE_LOG_DAYS), zone),
        ),
        demoMedication(
            id = COLD_AND_FLU_ID,
            name = "NIGHTTIME COLD & FLU",
            strength = "325 mg",
            // Only the product's strength is known, and it is its acetaminophen content.
            ingredients = listOf(
                "ACETAMINOPHEN" to "325 MG",
                "DEXTROMETHORPHAN HYDROBROMIDE" to null,
                "DOXYLAMINE SUCCINATE" to null,
            ),
            doseAmount = 2.0,
            doseTimes = listOf(NIGHT_DOSE),
            quantityOnHand = COLD_AND_FLU_TABLETS_ON_HAND,
            startDate = coldAndFluStart,
            createdAt = startOfDay(coldAndFluStart, zone),
        ),
        demoMedication(
            id = TYLENOL_ID,
            name = "TYLENOL EXTRA STRENGTH",
            strength = "500 mg",
            ingredients = listOf("ACETAMINOPHEN" to "500 MG"),
            doseAmount = 2.0,
            doseTimes = listOf(MORNING_DOSE, EVENING_DOSE),
            quantityOnHand = TYLENOL_TABLETS_ON_HAND,
            startDate = tylenolStart,
            createdAt = startOfDay(tylenolStart, zone),
        ),
    )
}

/** Builds a medication; [ingredients] pairs each Health Canada name with its strength, if known. */
private fun demoMedication(
    id: Long,
    name: String,
    strength: String,
    ingredients: List<Pair<String, String?>>,
    doseAmount: Double,
    doseTimes: List<LocalTime>,
    quantityOnHand: Double,
    startDate: LocalDate,
    createdAt: Instant,
): DemoMedication =
    DemoMedication(
        medication = Medication(
            id = id,
            name = name,
            strength = strength,
            doseAmount = doseAmount,
            doseUnit = DoseUnit.TABLET.storageKey,
            dosesPerDay = doseTimes.size,
            doseTimes = doseTimes,
            quantityOnHand = quantityOnHand,
            startDate = startDate,
            createdAt = createdAt,
        ),
        ingredients = ingredients.map { (fullName, ingredientStrength) ->
            MedicationIngredient(
                medicationId = id,
                baseName = baseIngredientName(fullName),
                fullName = fullName,
                strength = ingredientStrength,
            )
        },
    )

/**
 * The dose history at [now]: the fixed pattern for the days before today, then today's doses so
 * far.
 *
 * The dose times come from scheduledDosesFor, the same function the screens use, so each log
 * lands on a dose they know about. That also keeps them right across a clock change.
 */
private fun demoDoseLogs(medications: List<Medication>, now: Instant, zone: ZoneId): List<DoseLog> {
    val today = now.atZone(zone).toLocalDate()
    return pastDoseLogs(medications, today, zone) + todaysDoseLogs(medications, now, today, zone)
}

/** A log for each dose from [DOSE_LOG_DAYS] days ago to yesterday, following the fixed pattern. */
private fun pastDoseLogs(medications: List<Medication>, today: LocalDate, zone: ZoneId): List<DoseLog> {
    val days = (DOSE_LOG_DAYS downTo 1L).map { today.minusDays(it) }
    val doses = days.flatMap { day ->
        medications.flatMap { medication ->
            scheduledDosesFor(medication, day, zone).map { scheduledAt -> medication.id to scheduledAt }
        }
    }
    return doses
        .sortedWith(compareBy({ (_, scheduledAt) -> scheduledAt }, { (medicationId, _) -> medicationId }))
        .mapIndexed { index, (medicationId, scheduledAt) ->
            // Counted from 1, so the first dose is not a multiple of the intervals.
            demoDoseLog(medicationId, scheduledAt, statusAt(position = index + 1))
        }
}

/**
 * Today's doses that are past their grace period at [now], all taken, so the demo never opens on
 * a missed dose, whatever the time of day. They stay out of the pattern, which would otherwise
 * miss some of them. Upcoming and due doses get no log, so one can be marked taken live.
 */
private fun todaysDoseLogs(
    medications: List<Medication>,
    now: Instant,
    today: LocalDate,
    zone: ZoneId,
): List<DoseLog> =
    medications.flatMap { medication ->
        scheduledDosesFor(medication, today, zone)
            .filter { scheduledAt -> isPastDue(scheduledAt, now) }
            .map { scheduledAt -> demoDoseLog(medication.id, scheduledAt, DoseStatus.TAKEN) }
    }

private fun statusAt(position: Int): DoseStatus = when {
    position % MISSED_DOSE_INTERVAL == 0 -> DoseStatus.MISSED
    position % SKIPPED_DOSE_INTERVAL == 0 -> DoseStatus.SKIPPED
    else -> DoseStatus.TAKEN
}

private fun demoDoseLog(medicationId: Long, scheduledAt: Instant, status: DoseStatus): DoseLog =
    DoseLog(
        medicationId = medicationId,
        scheduledAt = scheduledAt,
        takenAt = if (status == DoseStatus.TAKEN) scheduledAt.plus(TAKEN_DELAY) else null,
        status = status,
    )

private fun demoHealthEntries(today: LocalDate, zone: ZoneId): List<HealthEntry> {
    fun readingTime(daysAgo: Long): Instant = at(today.minusDays(daysAgo), READING_TIME, zone)

    val bloodPressure = BLOOD_PRESSURE_READINGS.mapIndexed { index, (systolic, diastolic) ->
        val daysAgo = BLOOD_PRESSURE_READINGS.size - index.toLong()
        HealthEntry(
            type = HealthEntryType.BLOOD_PRESSURE,
            value = systolic,
            secondaryValue = diastolic,
            recordedAt = readingTime(daysAgo),
        )
    }
    return bloodPressure +
        everySecondDay(HealthEntryType.HEART_RATE, HEART_RATE_READINGS, ::readingTime) +
        everySecondDay(HealthEntryType.WEIGHT, WEIGHT_READINGS_KG, ::readingTime) +
        HealthEntry(
            type = HealthEntryType.BLOOD_GLUCOSE,
            value = GLUCOSE_MMOL_L,
            recordedAt = readingTime(GLUCOSE_DAYS_AGO),
        ) +
        kneePain(SYMPTOM_FIRST_SEVERITY, readingTime(SYMPTOM_FIRST_DAYS_AGO)) +
        kneePain(SYMPTOM_LATER_SEVERITY, readingTime(SYMPTOM_LATER_DAYS_AGO))
}

/** Entries of [type] for [values], oldest first, ending two days ago. */
private fun everySecondDay(
    type: HealthEntryType,
    values: List<Double>,
    readingTime: (daysAgo: Long) -> Instant,
): List<HealthEntry> =
    values.mapIndexed { index, value ->
        val daysAgo = (values.size - index) * READING_INTERVAL_DAYS
        HealthEntry(type = type, value = value, recordedAt = readingTime(daysAgo))
    }

private fun kneePain(severity: Int, recordedAt: Instant): HealthEntry =
    HealthEntry(
        type = HealthEntryType.SYMPTOM,
        text = SYMPTOM_TEXT,
        severity = severity,
        recordedAt = recordedAt,
    )

private fun completedVisit(today: LocalDate, zone: ZoneId): VisitWithItems {
    val date = today.minusDays(VISIT_DAYS_AGO)
    val recordedAt = at(date, VISIT_RECORDED_TIME, zone)
    return VisitWithItems(
        visit = Visit(
            id = COMPLETED_VISIT_ID,
            status = VisitStatus.COMPLETED,
            date = date,
            reason = COMPLETED_VISIT_REASON,
            doctorName = COMPLETED_VISIT_DOCTOR,
            transcript = COMPLETED_VISIT_TRANSCRIPT,
            notes = COMPLETED_VISIT_NOTES,
            createdAt = recordedAt,
        ),
        items = listOf(
            demoItem(VisitItemType.FOLLOW_UP, FOLLOW_UP_DONE, recordedAt, done = true),
            demoItem(VisitItemType.FOLLOW_UP, FOLLOW_UP_OPEN, recordedAt),
        ),
    )
}

private fun plannedVisit(today: LocalDate, zone: ZoneId): VisitWithItems {
    val plannedAt = at(today.minusDays(1), VISIT_RECORDED_TIME, zone)
    return VisitWithItems(
        visit = Visit(
            id = PLANNED_VISIT_ID,
            status = VisitStatus.PLANNED,
            date = today.plusDays(PLANNED_VISIT_DAYS_AHEAD),
            reason = PLANNED_VISIT_REASON,
            createdAt = plannedAt,
        ),
        items = PLANNED_VISIT_QUESTIONS.map { demoItem(VisitItemType.QUESTION, it, plannedAt) },
    )
}

private fun demoItem(
    type: VisitItemType,
    text: String,
    createdAt: Instant,
    done: Boolean = false,
): VisitItem = VisitItem(type = type, text = text, done = done, createdAt = createdAt)

private fun at(date: LocalDate, time: LocalTime, zone: ZoneId): Instant =
    date.atTime(time).atZone(zone).toInstant()

private fun startOfDay(date: LocalDate, zone: ZoneId): Instant = date.atStartOfDay(zone).toInstant()
