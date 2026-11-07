package ca.kpu.visitwise.data.drugs

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction

/**
 * One marketed human drug product from Health Canada's Drug Product Database. Stored in the
 * read-only `drug_products` table of [DrugDatabase].
 *
 * @property din Drug Identification Number, the 8 digits printed on the box, for example
 * "00878928".
 * @property brandName Product name, for example "NORVASC".
 * @property company Company that holds the DIN, if listed.
 * @property form First pharmaceutical form listed, for example "TABLET" or "SOLUTION", if any.
 */
@Entity(tableName = "drug_products")
data class DrugProduct(
    @PrimaryKey val din: String,
    val brandName: String,
    val company: String?,
    val form: String?,
)

/**
 * One active ingredient of a [DrugProduct]. Stored in the read-only `drug_ingredients` table.
 *
 * @property name Ingredient as Health Canada lists it, including any salt in brackets, for
 * example "AMLODIPINE (AMLODIPINE BESYLATE)".
 * @property strength Amount with its unit, for example "5 MG", if listed.
 */
@Entity(
    tableName = "drug_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = DrugProduct::class,
            parentColumns = ["din"],
            childColumns = ["din"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("din")],
)
data class DrugIngredient(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val din: String,
    val name: String,
    val strength: String?,
)

/** A product with all its active ingredients, read together. */
data class DrugProductWithIngredients(
    @Embedded val product: DrugProduct,
    @Relation(parentColumn = "din", entityColumn = "din")
    val ingredients: List<DrugIngredient>,
)

/** Reads the bundled drug data. There are no writes: the data only changes with an app update. */
@Dao
interface DrugDao {

    /** The product with [din], or null if it is not in the bundled data. */
    @Transaction
    @Query("SELECT * FROM drug_products WHERE din = :din")
    suspend fun findByDin(din: String): DrugProductWithIngredients?

    /**
     * Products whose brand name contains [text], or that have an ingredient whose name starts
     * with it, at most [limit]. Brand names that start with [text] come first, then the rest in
     * alphabetical order. SQLite's LIKE ignores case for these letters.
     *
     * [text] must already have its LIKE wildcards escaped with a backslash; see
     * [escapeForLike].
     */
    @Transaction
    @Query(
        """
        SELECT * FROM drug_products
        WHERE brandName LIKE '%' || :text || '%' ESCAPE '\'
           OR din IN (SELECT din FROM drug_ingredients WHERE name LIKE :text || '%' ESCAPE '\')
        ORDER BY CASE WHEN brandName LIKE :text || '%' ESCAPE '\' THEN 0 ELSE 1 END, brandName, din
        LIMIT :limit
        """
    )
    suspend fun search(text: String, limit: Int): List<DrugProductWithIngredients>
}

/**
 * Escapes LIKE's wildcards (% and _) and the escape character itself in [text], so a search for
 * "5%" looks for those characters instead of matching everything.
 */
fun escapeForLike(text: String): String =
    text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

/**
 * Health Canada's list of marketed human drugs, shipped inside the app so medicine lookups work
 * with no internet connection and answer instantly. It is kept apart from [ca.kpu.visitwise.data.local.VisitWiseDatabase]
 * because it is reference data, not the patient's: it is replaced as a whole when the app is
 * updated and never backed up or deleted with the patient's data.
 *
 * The file is built by tools/build_drug_database.py from Health Canada's data extract and
 * placed in assets/databases/drugs.db. To ship newer data, run the script and raise [version]:
 * the old copy on the phone is then thrown away and the new one copied in.
 */
@Database(entities = [DrugProduct::class, DrugIngredient::class], version = 1, exportSchema = true)
abstract class DrugDatabase : RoomDatabase() {

    abstract fun drugDao(): DrugDao

    companion object {
        private const val FILE_NAME = "drugs.db"
        private const val ASSET_PATH = "databases/drugs.db"

        /** Opens the drug database, copying it out of the app's assets the first time. */
        fun create(context: Context): DrugDatabase =
            Room.databaseBuilder(context, DrugDatabase::class.java, FILE_NAME)
                .createFromAsset(ASSET_PATH)
                // Reference data only: a new version simply replaces the old copy.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
