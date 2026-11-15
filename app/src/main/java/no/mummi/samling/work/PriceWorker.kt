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
        val itemId = inputData.getString(KEY_ITEM) ?: return Result.success()
        val item = app.repository.get(itemId)?.takeIf { it.deletedAt == null }
        if (item == null) {
            queue.finished(itemId, id, outcome = null, counted = false)
            return Result.success()
        }
        val outcome: PriceOutcome? = try {
            val result = app.priceLookup.lookup(item)
            if (result.midNok == null) PriceOutcome(error = null, detail = result.note)
            else {
                val latest = app.repository.pricePoints(itemId).first().lastOrNull()
                val same = latest != null && latest.checkedAt == result.checkedAt &&
                    latest.lowNok == result.lowNok && latest.highNok == result.highNok
                // The shared price is reused for a month: the same answer again is not a new point in the history.
                if (!same) app.repository.addPricePoint(result.toPoint(itemId))
                null
            }
        } catch (e: RecognitionException) {
            if (e.kind == RecognitionException.Kind.Network && runAttemptCount < MAX_NETWORK_RETRIES) return Result.retry()
            PriceOutcome(
                error = e.kind,
                detail = e.message?.takeIf { e.kind == RecognitionException.Kind.Other || e.kind == RecognitionException.Kind.Refused },
            )
        }
        queue.finished(itemId, id, outcome, counted = true)
        return Result.success()
    }

    companion object {
        const val KEY_ITEM = "itemId"
        private const val MAX_NETWORK_RETRIES = 3
    }
}
