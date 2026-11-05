package ca.kpu.visitwise.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * The app's Room database: lists every table and gives access to each DAO.
 *
 * When a table changes, raise [version] and add a migration, or users lose their data on update.
 * The exported schema in app/schemas shows exactly what changed between versions.
 *
 * Version history:
 * 1. First release of the tables.
 * 2. Added Medication.createdAt. Room writes this migration itself (an AutoMigration) by
 *    comparing schemas 1.json and 2.json: it adds the column with its default of 0.
 */
@Database(
    entities = [
        Visit::class,
        VisitItem::class,
        Medication::class,
        MedicationIngredient::class,
        DoseLog::class,
        HealthEntry::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class VisitWiseDatabase : RoomDatabase() {

    /** Access to the `visits` table. */
    abstract fun visitDao(): VisitDao

    /** Access to the `visit_items` table. */
    abstract fun visitItemDao(): VisitItemDao

    /** Access to the `medications` table. */
    abstract fun medicationDao(): MedicationDao

    /** Access to the `medication_ingredients` table. */
    abstract fun medicationIngredientDao(): MedicationIngredientDao

    /** Access to the `dose_logs` table. */
    abstract fun doseLogDao(): DoseLogDao

    /** Access to the `health_entries` table. */
    abstract fun healthEntryDao(): HealthEntryDao

    companion object {

        /** File name of the database in the app's private databases folder. */
        private const val DATABASE_NAME = "visitwise.db"

        /**
         * Builds the database stored on the device. Call this only once (from AppContainer),
         * because each instance keeps its own connections and change tracking.
         */
        fun create(context: Context): VisitWiseDatabase =
            Room.databaseBuilder(context, VisitWiseDatabase::class.java, DATABASE_NAME).build()
    }
}
