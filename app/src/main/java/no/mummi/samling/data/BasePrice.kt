package no.mummi.samling.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * The market price of a catalog entry as a typical used piece (one web search shared by every copy).
 * Each owned item then gets its own estimate by adjusting this for its condition, box, stamps and so on,
 * which needs no new search. Local cache only: not synced and not part of the backup.
 */
@Entity(tableName = "base_prices", primaryKeys = ["catalogId", "category"])
data class BasePrice(
    val catalogId: String,
    /** Category name: a bowl with a mug's illustration is priced apart from the mug. */
    val category: String,
    val checkedAt: Long,
    val lowNok: Int?,
    val highNok: Int?,
    val basis: String,
    val confidence: String,
    val note: String?,
    /** JSON array of {title,url}. */
    val sourcesJson: String,
) {
    /** A found price is reused for a month; "nothing found" is tried again after a week. */
    fun isFresh(now: Long): Boolean {
        // "nothing found" by an older version of the search may well be found now
        if (lowNok == null && highNok == null && checkedAt < no.mummi.samling.ai.PriceSearch.since) return false
        val maxAge = if (lowNok == null && highNok == null) 7 * DAY else 30 * DAY
        return now - checkedAt in 0 until maxAge
    }

    private companion object { const val DAY = 24L * 60 * 60 * 1000 }
}

@Dao
interface BasePriceDao {
    @Query("SELECT * FROM base_prices WHERE catalogId = :catalogId AND category = :category")
    suspend fun get(catalogId: String, category: String): BasePrice?

    @Query("SELECT * FROM base_prices")
    fun observeAll(): kotlinx.coroutines.flow.Flow<List<BasePrice>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(price: BasePrice)
}
