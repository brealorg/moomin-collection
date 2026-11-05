package no.mummi.samling.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * One dated market-price estimate for an item. Kept as a list (never overwritten) so the price
 * development over time can be shown. Sync-ready like the items: UUID key, no autoincrement.
 */
@Entity(tableName = "price_points", indices = [Index("itemId")])
data class PricePoint(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val itemId: String,
    val checkedAt: Long,
    val lowNok: Int?,
    val highNok: Int?,
    /** ai.PriceBasis name. */
    val basis: String,
    /** ai.PriceConfidence name. */
    val confidence: String,
    val note: String?,
    /** JSON array of {title,url}. */
    val sourcesJson: String,
)

@Dao
interface PricePointDao {
    @Query("SELECT * FROM price_points WHERE itemId = :itemId ORDER BY checkedAt")
    fun observeFor(itemId: String): Flow<List<PricePoint>>

    @Query("SELECT * FROM price_points ORDER BY checkedAt")
    fun observeAll(): Flow<List<PricePoint>>

    @Query("SELECT * FROM price_points")
    suspend fun getAll(): List<PricePoint>

    /** Removes estimates that found no price at all (older versions stored those). */
    @Query("DELETE FROM price_points WHERE lowNok IS NULL AND highNok IS NULL")
    suspend fun deleteEmpty()

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insert(point: PricePoint)
}

/** Like-for-like change: only items looked up at least twice, so more coverage never looks like a price rise. */
data class MarketChange(val items: Int, val previousNok: Long, val latestNok: Long) {
    val deltaNok: Long get() = latestNok - previousNok
    val percent: Double get() = if (previousNok == 0L) 0.0 else deltaNok * 100.0 / previousNok
}

/** Compares each such item's latest estimate with its previous one (midpoints). Null if no item qualifies. */
fun marketChange(points: List<PricePoint>): MarketChange? {
    var items = 0; var previous = 0L; var latest = 0L
    points.groupBy { it.itemId }.values.forEach { list ->
        val sorted = list.sortedBy { it.checkedAt }
        if (sorted.size < 2) return@forEach
        val last = no.mummi.samling.ai.PriceEstimate.fromPoint(sorted[sorted.size - 1]).midNok
        val before = no.mummi.samling.ai.PriceEstimate.fromPoint(sorted[sorted.size - 2]).midNok
        if (last != null && before != null) { items++; previous += before; latest += last }
    }
    return if (items == 0) null else MarketChange(items, previous, latest)
}
