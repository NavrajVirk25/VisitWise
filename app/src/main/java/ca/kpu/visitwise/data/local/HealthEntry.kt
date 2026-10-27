package ca.kpu.visitwise.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

/** Kind of reading or note in the health log. */
enum class HealthEntryType {
    BLOOD_PRESSURE,
    HEART_RATE,
    WEIGHT,
    BLOOD_GLUCOSE,
    TEMPERATURE,
    SYMPTOM,
}

/**
 * One reading or symptom in the health log. Stored in the `health_entries` table.
 *
 * Which fields are filled depends on [type]: a blood pressure uses [value] for systolic and
 * [secondaryValue] for diastolic, other vitals use only [value], and a symptom uses [text]
 * and [severity].
 *
 * @property id Row ID that Room generates when the entry is first inserted (leave as 0).
 * @property type What was measured or noted.
 * @property value Main number of the reading.
 * @property secondaryValue Second number, used only by blood pressure.
 * @property text Description of a symptom.
 * @property severity How bad a symptom is, from 1 (mild) to 10 (worst).
 * @property recordedAt When the reading was taken or the symptom noticed.
 */
@Entity(tableName = "health_entries")
data class HealthEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: HealthEntryType,
    val value: Double? = null,
    val secondaryValue: Double? = null,
    val text: String? = null,
    val severity: Int? = null,
    val recordedAt: Instant,
)
