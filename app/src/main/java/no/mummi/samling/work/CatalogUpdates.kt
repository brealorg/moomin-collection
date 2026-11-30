package no.mummi.samling.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no.mummi.samling.MainActivity
import no.mummi.samling.MummiApplication
import no.mummi.samling.R
import no.mummi.samling.data.AppLanguage
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.Category
import no.mummi.samling.data.ShopCatalog
import org.json.JSONArray
import org.json.JSONObject

/** What Settings shows about the weekly shop check. */
data class CatalogUpdateState(
    val checking: Boolean = false,
    /** When the last check finished (0 = never). */
    val lastCheck: Long = 0,
    /** Null when the last check worked; otherwise a short reason. */
    val error: String? = null,
    /** Names the last successful check added (empty = nothing new). */
    val lastAdded: List<String> = emptyList(),
)

/**
 * Once a week, looks at Moomin Arabia's product list for tableware the catalog does not have, and adds it with the
 * shop's picture, description and English/Norwegian/Finnish names (see [ShopCatalog]). The entries live in the
 * app's files (catalog-new.json + catalog-new/<id>.jpg), so every phone keeps its own; a later app version that
 * bundles the product takes over the entry (same product id).
 */
class CatalogUpdates(private val context: Context, private val catalog: Catalog) {
    private val prefs = context.getSharedPreferences("catalog_updates", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "catalog-new.json")
    private val imageDir = File(context.filesDir, "catalog-new")
    private val lock = Mutex()

    private val mutableState = MutableStateFlow(
        CatalogUpdateState(
            lastCheck = prefs.getLong("last_check", 0),
            error = prefs.getString("error", null),
            lastAdded = prefs.getString("last_added", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
        )
    )
    val state: StateFlow<CatalogUpdateState> = mutableState

    /** Puts the saved shop entries into the catalog (at app start). */
    fun load() {
        val list = runCatching { JSONArray(file.readText()) }.getOrNull() ?: return
        catalog.setFetched((0 until list.length()).mapNotNull { runCatching { fromJson(list.getJSONObject(it)) }.getOrNull() })
    }

    /** The weekly background check (WorkManager runs it; the first run is right after install). */
    fun schedule() {
        val request = PeriodicWorkRequestBuilder<CatalogUpdateWorker>(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Checks now; returns the entries it added. Problems end up in [state], not as exceptions. */
    suspend fun check(notify: Boolean): List<CatalogEntry> = lock.withLock {
        mutableState.value = mutableState.value.copy(checking = true)
        val result = runCatching { withContext(Dispatchers.IO) { checkShop() } }
        // stopped by the system: not a failed check, and nothing is recorded
        result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) { mutableState.value = mutableState.value.copy(checking = false); throw it } }
        val now = System.currentTimeMillis()
        val added = result.getOrNull().orEmpty()
        val error = result.exceptionOrNull()?.let { e ->
            android.util.Log.w(TAG, "Shop check failed", e)
            e.message?.take(120) ?: e.javaClass.simpleName
        }
        prefs.edit().putLong("last_check", now).putString("error", error)
            .apply { if (error == null) putString("last_added", added.joinToString("\n") { it.name }) }
            .apply()
        mutableState.value = CatalogUpdateState(
            checking = false, lastCheck = now, error = error,
            lastAdded = if (error == null) added.map { it.name } else mutableState.value.lastAdded,
        )
        if (notify && added.isNotEmpty()) notifyAdded(added)
        added
    }

    private fun checkShop(): List<CatalogEntry> {
        val products = fetchAll("")
        val seen = prefs.getStringSet("seen", emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
        var found = ShopCatalog.findNew(products, catalog, seen)
        if (found.added.isNotEmpty()) {
            // names in the other languages only when there is something new to name
            val no = fetchAll("/no-no").associateBy { it.id }
            val fi = fetchAll("/fi-fi").associateBy { it.id }
            found = ShopCatalog.findNew(products, catalog, seen, no, fi)
        }
        val added = found.added.map { e -> e.copy(localImage = products.firstOrNull { it.id in e.shopIds }?.imageUrl?.let { saveImage(e.id, it) }) }
        prefs.edit().putStringSet("seen", (seen + found.known).map { it.toString() }.toSet()).apply()
        if (added.isNotEmpty()) {
            val all = catalog.fetched.value + added
            // via a temp file: an interrupted write must not leave a broken file that loses every shop entry
            val tmp = java.io.File(file.path + ".tmp")
            tmp.writeText(JSONArray(all.map(::toJson)).toString())
            if (!tmp.renameTo(file)) { tmp.delete(); error("could not save the shop entries") }
            catalog.setFetched(all)
            android.util.Log.i(TAG, "Added ${added.size} from the shop: ${added.joinToString { it.name }}")
        }
        return added
    }

    /** Every page of the product list in one language ("" = English). */
    private fun fetchAll(locale: String): List<ShopCatalog.Product> {
        val all = mutableListOf<ShopCatalog.Product>()
        for (page in 1..MAX_PAGES) {
            val list = ShopCatalog.parse(get("${ShopCatalog.SHOP}$locale/products.json?limit=250&page=$page").decodeToString())
            if (list.isEmpty()) break
            all += list
            Thread.sleep(500)   // be gentle with the shop
        }
        if (all.isEmpty()) error("The shop returned no products")
        return all
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "MummiSamling (private collection app)")
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode} from ${URL(url).host}")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    /** The shop's product photo, at most 480 px like the bundled pictures; a file URI, or null if it fails. */
    private fun saveImage(id: String, url: String): String? = runCatching {
        val bytes = get(url)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val scale = 480f / maxOf(bitmap.width, bitmap.height)
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        imageDir.mkdirs()
        val out = File(imageDir, "$id.jpg")
        out.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        "file://" + out.absolutePath
    }.getOrNull()

    private fun notifyAdded(added: List<CatalogEntry>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val res = localized()
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, res.getString(R.string.notif_catalog_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val text = added.joinToString(", ") { it.name }
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_price)
            .setContentTitle(res.getString(R.string.notif_catalog_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun localized(): android.content.res.Resources {
        val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(AppLanguage.from(saved).tag)) }
        return context.createConfigurationContext(config).resources
    }

    private fun toJson(e: CatalogEntry) = JSONObject().apply {
        put("id", e.id); put("name", e.name); put("category", e.category.name)
        e.description?.let { put("description", it) }
        e.moreUrl?.let { put("moreUrl", it) }
        e.nameFi?.let { put("nameFi", it) }
        put("namesNo", JSONArray(e.namesNo))
        put("shopIds", JSONArray(e.shopIds))
        e.localImage?.let { put("localImage", it) }
        put("fetchedAt", e.fetchedAt ?: 0L)
    }

    private fun fromJson(o: JSONObject): CatalogEntry {
        fun str(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }
        fun list(k: String) = o.optJSONArray(k)
        return CatalogEntry(
            id = o.getString("id"), name = o.getString("name"), otherNames = emptyList(),
            category = runCatching { Category.valueOf(o.getString("category")) }.getOrDefault(Category.Annet),
            year = null, yearEnd = null, ongoing = true, season = null, series = null, designer = null, motifSource = null, stamp = null,
            description = str("description"), moreUrl = str("moreUrl"), nameFi = str("nameFi"),
            namesNo = list("namesNo")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            shopIds = list("shopIds")?.let { a -> (0 until a.length()).map { a.getLong(it) } }.orEmpty(),
            localImage = str("localImage")?.takeIf { File(it.removePrefix("file://")).isFile },
            fetchedAt = o.optLong("fetchedAt", 0L),
        )
    }

    companion object {
        private const val TAG = "CatalogUpdates"
        private const val WORK = "catalog-update"
        private const val CHANNEL = "catalog_updates"
        private const val NOTIFICATION_ID = 4102
        private const val MAX_PAGES = 10
    }
}

/** Runs the weekly shop check; a failed check waits for next week (Settings shows why). */
class CatalogUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as MummiApplication).catalogUpdates.check(notify = true)
        return Result.success()
    }
}
