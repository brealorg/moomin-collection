package no.mummi.samling.ai

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.mummi.samling.data.BasePriceDao
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.Category
import no.mummi.samling.data.CollectionItem

/**
 * Picks the cheapest way to price an item:
 * - Linked to a catalog entry: the entry's shared price (one web search per entry, reused for a month),
 *   adjusted to this piece without a new search. Takes seconds when the shared price is already there.
 * - Anything else (no catalog link, sets, the user's own catalog entries): a full web search for the item.
 */
class PriceLookup(
    private val estimator: PriceEstimator,
    private val bases: BasePriceDao,
    private val catalog: Catalog,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private companion object { const val DAY = 24L * 60 * 60 * 1000 }

    /** One search per entry at a time: two copies of the same mug in the queue share one search. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** [retry]: the user asked again, so a shared "nothing found" older than a day is searched again (see [base]). */
    suspend fun lookup(item: CollectionItem, retry: Boolean = false): PriceEstimate {
        val entry = catalog.find(item.catalogId)
        if (entry == null || entry.custom || item.category == Category.Sett) return estimator.estimate(item)
        val base = base(entry, item.category, refresh = false, retryNoData = retry)
        return try {
            estimator.adjust(item, base)
        } catch (e: RecognitionException) {
            // Without a network the queue tries again later; any other trouble with the small adjustment
            // call falls back to the unadjusted shared price rather than losing the search.
            if (e.kind == RecognitionException.Kind.Network) throw e
            base
        }
    }

    /**
     * The shared price of [entry] as [category], searched only when missing or too old. With [refresh] a stored price
     * older than a day is searched again (a queued price guide refresh); a younger one is kept. With [retryNoData] only a
     * stored "nothing found" older than a day is searched again; a found price is kept for its month.
     */
    suspend fun base(
        entry: no.mummi.samling.data.CatalogEntry,
        category: Category,
        refresh: Boolean,
        retryNoData: Boolean = false,
    ): PriceEstimate {
        val key = entry.id + "|" + category.name
        return locks.getOrPut(key) { Mutex() }.withLock {
            bases.get(entry.id, category.name)
                ?.takeIf { it.isFresh(now()) && (!refresh || now() - it.checkedAt < DAY) }
                ?.takeIf { !retryNoData || it.lowNok != null || it.highNok != null || now() - it.checkedAt < DAY }
                ?.let { return@withLock PriceEstimate.fromBase(it) }
            estimator.estimateBase(entry, category).also { bases.put(it.toBase(entry.id, category.name)) }
        }
    }
}
