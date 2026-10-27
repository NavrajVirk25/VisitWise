package ca.kpu.visitwise.data.local

import androidx.room.TypeConverter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Separator between the times in a stored dose-time list, for example "08:00,20:00". */
private const val TIME_SEPARATOR = ","

/** 24-hour "HH:mm" format used to store each dose time. */
private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Tells Room how to store types that SQLite has no column type for. Each pair turns a value
 * into a column value and back.
 *
 * Enums need no converter here: Room already stores an enum as its name, for example
 * "PLANNED", which keeps the column readable and safe if the enum's order changes.
 */
class Converters {

    /** Stores a date as the number of days since 1970-01-01, so dates sort correctly in SQL. */
    @TypeConverter
    fun localDateToEpochDay(date: LocalDate?): Long? = date?.toEpochDay()

    /** Reads a date stored by [localDateToEpochDay]. */
    @TypeConverter
    fun epochDayToLocalDate(epochDay: Long?): LocalDate? = epochDay?.let(LocalDate::ofEpochDay)

    /** Stores an instant as milliseconds since 1970-01-01 UTC, so times sort correctly in SQL. */
    @TypeConverter
    fun instantToEpochMilli(instant: Instant?): Long? = instant?.toEpochMilli()

    /** Reads an instant stored by [instantToEpochMilli]. */
    @TypeConverter
    fun epochMilliToInstant(epochMilli: Long?): Instant? = epochMilli?.let(Instant::ofEpochMilli)

    /** Stores dose times as comma-separated "HH:mm" text, for example "08:00,20:00". */
    @TypeConverter
    fun localTimesToText(times: List<LocalTime>): String =
        times.joinToString(TIME_SEPARATOR) { it.format(TIME_FORMATTER) }

    /** Reads dose times stored by [localTimesToText]. */
    @TypeConverter
    fun textToLocalTimes(text: String): List<LocalTime> {
        // Splitting "" would give one empty piece, which is not a valid time.
        if (text.isBlank()) return emptyList()
        return text.split(TIME_SEPARATOR).map { LocalTime.parse(it, TIME_FORMATTER) }
    }
}
