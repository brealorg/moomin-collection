package no.mummi.samling.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import no.mummi.samling.MummiApplication
import no.mummi.samling.ai.RecognitionException

/** Prices one item (see [PriceQueue]). Always ends as success so the rest of its chain runs; problems are recorded. */
class PriceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as MummiApplication
        val queue = app.priceQueue
        inputData.getString(KEY_BASE_ID)?.let { return base(app, it, inputData.getString(KEY_BASE_CATEGORY)) }
        val itemId = inputData.getString(KEY_ITEM) ?: return Result.success()
        val item = app.repository.get(itemId)?.takeIf { it.deletedAt == null }
        if (item == null) {
            queue.finished(itemId, id, outcome = null, counted = false)
            return Result.success()
        }
        val outcome: PriceOutcome? = try {
            val result = app.priceLookup.lookup(item, retry = inputData.getBoolean(KEY_RETRY, false))
            // When the search was made (a shared "nothing found" may be from an earlier check), so the retry waits a day from it.
            if (result.midNok == null) PriceOutcome(error = null, detail = result.note, at = result.checkedAt)
            else {
                val latest = app.repository.pricePoints(itemId).first().lastOrNull()
                val same = latest != null && latest.checkedAt == result.checkedAt &&
                    latest.lowNok == result.lowNok && latest.highNok == result.highNok
                // The shared price is reused for a month: the same answer again is not a new point in the history.
                if (!same) app.repository.addPricePoint(result.toPoint(itemId))
                null
            }
        } catch (e: RecognitionException) {
            if ((e.kind == RecognitionException.Kind.Network || e.kind == RecognitionException.Kind.Busy) && runAttemptCount < MAX_NETWORK_RETRIES) return Result.retry()
            PriceOutcome(
                error = e.kind,
                detail = e.message?.takeIf { e.kind == RecognitionException.Kind.Other }, // known kinds have a translated message
            )
        }
        queue.finished(itemId, id, outcome, counted = true)
        return Result.success()
    }

    /** Only the shared catalog price (the wishlist's price guide); nothing is saved on an item. */
    private suspend fun base(app: MummiApplication, catalogId: String, categoryName: String?): Result {
        val entry = app.catalog.find(catalogId)
        val category = categoryName?.let { runCatching { no.mummi.samling.data.Category.valueOf(it) }.getOrNull() }
        if (entry != null && category != null) {
            try {
                app.priceLookup.base(entry, category, refresh = true)
            } catch (e: RecognitionException) {
                if ((e.kind == RecognitionException.Kind.Network || e.kind == RecognitionException.Kind.Busy) && runAttemptCount < MAX_NETWORK_RETRIES) return Result.retry()
                android.util.Log.w("PriceWorker", "Price guide for $catalogId failed: ${e.kind}")
            }
        }
        app.priceQueue.finished(null, id, outcome = null, counted = false)
        return Result.success()
    }

    companion object {
        const val KEY_ITEM = "itemId"
        const val KEY_RETRY = "retry"
        const val KEY_BASE_ID = "baseCatalogId"
        const val KEY_BASE_CATEGORY = "baseCategory"
        private const val MAX_NETWORK_RETRIES = 3
    }
}
