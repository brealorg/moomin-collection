package no.mummi.samling.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no.mummi.samling.MainActivity
import no.mummi.samling.R
import no.mummi.samling.ai.RecognitionException
import no.mummi.samling.data.AppLanguage
import no.mummi.samling.ui.message
import org.json.JSONObject

/** Where an item stands in the price queue. */
enum class PriceJob { None, Queued, Running }

/** The last price check that did not give a price: an error, or a search that found nothing. */
data class PriceOutcome(val error: RecognitionException.Kind?, val detail: String?, val at: Long = System.currentTimeMillis()) {
    val noData: Boolean get() = error == null

    /** A search found nothing less than a day ago: asking again now would only give the same answer. */
    fun recentNoData(now: Long = System.currentTimeMillis()): Boolean =
        noData && at >= no.mummi.samling.ai.PriceSearch.since && now - at in 0 until RETRY_AFTER_MS

    companion object { const val RETRY_AFTER_MS = 24L * 60 * 60 * 1000 }
}

/**
 * Price checks run in the background with WorkManager, so they go on when the app is closed and wait for a network.
 * Items are spread over [LANES] chains that run side by side; each item is its own short job
 * (well inside the system's 10-minute limit per job). A notification tells when the queue is empty.
 */
class PriceQueue(private val context: Context) {
    private val wm get() = WorkManager.getInstance(context)
    private val prefs = context.getSharedPreferences("price_queue", Context.MODE_PRIVATE)

    private val _outcomes = MutableStateFlow(loadOutcomes())
    /** itemId -> why the last check gave no price. Cleared when the item is queued again or gets a price. */
    val outcomes: StateFlow<Map<String, PriceOutcome>> = _outcomes

    /** Each unfinished job carries the item id as a tag. */
    private val unfinished: Flow<List<WorkInfo>> =
        wm.getWorkInfosByTagFlow(TAG).map { list -> list.filter { !it.state.isFinished } }

    /** How many price checks are still waiting or running. */
    val pending: Flow<Int> = unfinished.map { it.size }

    fun job(itemId: String): Flow<PriceJob> = unfinished.map { list ->
        val mine = list.filter { itemTag(itemId) in it.tags }
        when {
            mine.any { it.state == WorkInfo.State.RUNNING } -> PriceJob.Running
            mine.isNotEmpty() -> PriceJob.Queued
            else -> PriceJob.None
        }
    }

    /**
     * Queues price checks for [ids] (items already waiting are skipped). [delayMs] lets a just-added item settle first:
     * the photo scan may still be filling in sticker, tag and stamp. [retry] (the user asked again): a shared catalog
     * price where nothing was found is searched again when it is more than a day old, instead of kept for a week.
     */
    suspend fun enqueue(ids: List<String>, delayMs: Long = 0, retry: Boolean = false) {
        val jobs = ids.distinct().map { id -> Job(itemTag(id), workDataOf(PriceWorker.KEY_ITEM to id, PriceWorker.KEY_RETRY to retry), id) }
        enqueueJobs(jobs, delayMs)
    }

    /**
     * Queues the shared catalog price (no item estimate) for each (catalog id, category): the wishlist's price guide.
     * Not counted in the "prices checked" notification.
     */
    suspend fun enqueueBases(keys: List<Pair<String, no.mummi.samling.data.Category>>) {
        val jobs = keys.distinct().map { (catalogId, category) ->
            Job(baseTag(catalogId, category.name), workDataOf(PriceWorker.KEY_BASE_ID to catalogId, PriceWorker.KEY_BASE_CATEGORY to category.name), null)
        }
        enqueueJobs(jobs, 0)
    }

    private class Job(val tag: String, val data: androidx.work.Data, val itemId: String?)

    /** One enqueue at a time: two at once (the automatic check and a tap) could both see an item as not queued. */
    private val enqueueLock = Mutex()

    private suspend fun enqueueJobs(jobs: List<Job>, delayMs: Long) = enqueueLock.withLock { withContext(Dispatchers.IO) {
        val waiting = wm.getWorkInfosByTag(TAG).get().filter { !it.state.isFinished }
        val queued = waiting.flatMap { it.tags }.toSet()
        val laneLoad = IntArray(LANES) { lane -> waiting.count { laneTag(lane) in it.tags } }
        val fresh = jobs.filter { it.tag !in queued }
        clearOutcomes(fresh.mapNotNull { it.itemId })
        for (job in fresh) {
            val lane = laneLoad.indices.minBy { laneLoad[it] }
            laneLoad[lane]++
            val request = OneTimeWorkRequestBuilder<PriceWorker>()
                .setInputData(job.data)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .addTag(TAG).addTag(job.tag).addTag(laneTag(lane))
                .build()
            // Jobs never end as failed (errors are recorded instead), so a chain keeps going after a bad item.
            // .result.get(): wait until it is stored, so the next enqueue sees it as queued
            wm.enqueueUniqueWork("price-lane-$lane", ExistingWorkPolicy.APPEND_OR_REPLACE, request).result.get()
        }
    } }

    fun cancelAll() { wm.cancelAllWorkByTag(TAG) }

    // ---- finishing: outcomes, counts and the notification ----

    private val finishLock = Mutex()
    /** Jobs that have returned but may still show as running in WorkManager for a moment. */
    private val finishedJobs = mutableSetOf<UUID>()

    /**
     * Called by each job at its end: [outcome] null = a price was saved; [counted] false = not an item estimate
     * (skipped item, or a shared catalog price for the wishlist). [itemId] null = no item to record an outcome on.
     */
    suspend fun finished(itemId: String?, jobId: UUID, outcome: PriceOutcome?, counted: Boolean) = finishLock.withLock {
        if (itemId != null) { if (outcome == null) clearOutcomes(listOf(itemId)) else setOutcome(itemId, outcome) }
        if (counted) {
            val edit = prefs.edit()
                .putInt("done", prefs.getInt("done", 0) + 1)
                .putInt("priced", prefs.getInt("priced", 0) + if (outcome == null) 1 else 0)
            val error = outcome?.error
            if (error != null) {
                edit.putInt("failed", prefs.getInt("failed", 0) + 1)
                if (!prefs.contains("first_error")) edit.putString("first_error", error.name)
            }
            edit.commit()
        }
        finishedJobs += jobId
        val othersLeft = withContext(Dispatchers.IO) {
            wm.getWorkInfosByTag(TAG).get().any { !it.state.isFinished && it.id !in finishedJobs }
        }
        if (!othersLeft) {
            notifyDone()
            prefs.edit().remove("done").remove("priced").remove("failed").remove("first_error").apply()
            finishedJobs.clear()
        }
    }

    /** Set by the app: no notification while the user is looking at the app (the screen shows the result). */
    @Volatile var appVisible: () -> Boolean = { false }

    private fun notifyDone() {
        val done = prefs.getInt("done", 0)
        if (done == 0 || appVisible()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val res = localized()
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, res.getString(R.string.notif_price_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val failed = prefs.getInt("failed", 0)
        val firstError = prefs.getString("first_error", null)?.let { runCatching { RecognitionException.Kind.valueOf(it) }.getOrNull() }
        val text = buildString {
            append(res.getString(R.string.notif_price_text, prefs.getInt("priced", 0), done))
            if (failed > 0 && firstError != null) append(" ").append(res.getString(R.string.notif_price_failed, failed, res.getString(firstError.message)))
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_price)
            .setContentTitle(res.getString(R.string.notif_price_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    /** Resources in the language chosen in Settings (the worker has no activity to take it from). */
    private fun localized(): android.content.res.Resources {
        val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(AppLanguage.from(saved).tag)) }
        return context.createConfigurationContext(config).resources
    }

    // ---- outcome storage ----

    private fun loadOutcomes(): Map<String, PriceOutcome> = runCatching {
        val o = JSONObject(prefs.getString("outcomes", "{}")!!)
        o.keys().asSequence().associateWith { k ->
            val v = o.getJSONObject(k)
            PriceOutcome(
                error = v.optString("error").takeIf { it.isNotEmpty() }?.let { runCatching { RecognitionException.Kind.valueOf(it) }.getOrNull() },
                detail = v.optString("detail").takeIf { it.isNotEmpty() },
                at = v.optLong("at", 0L),  // saved before 0.9.4: old enough to try again
            )
        }
    }.getOrDefault(emptyMap())

    @Synchronized private fun save(map: Map<String, PriceOutcome>) {
        _outcomes.value = map
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, JSONObject().put("error", v.error?.name ?: "").put("detail", v.detail ?: "").put("at", v.at)) }
        prefs.edit().putString("outcomes", o.toString()).apply()
    }

    @Synchronized private fun setOutcome(id: String, outcome: PriceOutcome) = save(_outcomes.value + (id to outcome))

    @Synchronized private fun clearOutcomes(ids: List<String>) {
        if (ids.any { it in _outcomes.value }) save(_outcomes.value - ids.toSet())
    }

    companion object {
        const val TAG = "price"
        const val LANES = 3
        private const val CHANNEL = "price_checks"
        private const val NOTIFICATION_ID = 4101
        private fun itemTag(id: String) = "item:$id"
        private fun laneTag(lane: Int) = "lane:$lane"
        private fun baseTag(catalogId: String, category: String) = "base:$catalogId|$category"
    }
}
