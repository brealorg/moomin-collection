package no.mummi.samling

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import no.mummi.samling.ai.PriceEstimator
import no.mummi.samling.ai.Recognizer
import no.mummi.samling.data.Backup
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.CollectionRepository
import no.mummi.samling.data.MummiDatabase
import no.mummi.samling.data.PhotoStore
import no.mummi.samling.data.RoomBackupStore
import no.mummi.samling.data.SecretStore
import no.mummi.samling.data.Settings
import no.mummi.samling.data.toCatalogEntry

class MummiApplication : Application() {
    private val db: MummiDatabase by lazy { MummiDatabase.create(this) }
    val catalog: Catalog by lazy { Catalog.load(this) }
    val repository: CollectionRepository by lazy {
        CollectionRepository(db.collectionDao(), db.pricePointDao(), catalog) { settings.userName.value }
    }
    val photoStore: PhotoStore by lazy { PhotoStore(this) }
    val searchWords: no.mummi.samling.data.SearchWords by lazy { no.mummi.samling.data.SearchWords(this) }
    val settings: Settings by lazy { Settings(this, SecretStore(this), builtInKey()) }
    /** The key shipped in assets/api-key.txt, if the build has one. */
    private fun builtInKey(): String? = runCatching {
        assets.open("api-key.txt").bufferedReader().use { it.readText() }.trim()
    }.getOrNull()?.takeIf { it.startsWith("sk-ant-") }
    val backup: Backup by lazy { Backup(RoomBackupStore(db.collectionDao(), db.pricePointDao()), photoStore.directory, searchWords) }
    val recognitionStats: no.mummi.samling.data.RecognitionStats by lazy { no.mummi.samling.data.RecognitionStats(this) }
    val autoBackup: no.mummi.samling.data.AutoBackup by lazy { no.mummi.samling.data.AutoBackup(this, backup) }
    private val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    val sharing: no.mummi.samling.sync.SharingManager by lazy {
        no.mummi.samling.sync.SharingManager(this, appScope, repository, RoomBackupStore(db.collectionDao(), db.pricePointDao()), photoStore.directory)
    }
    val updates: no.mummi.samling.update.UpdateManager by lazy {
        val prefs = getSharedPreferences("update", MODE_PRIVATE)
        no.mummi.samling.update.UpdateManager(
            config = no.mummi.samling.update.UpdateConfig.load(this),
            http = no.mummi.samling.update.GitHubHttp(),
            installedVersionCode = runCatching {
                val info = packageManager.getPackageInfo(packageName, 0)
                if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
            }.getOrDefault(0),
            cacheDir = cacheDir,
            scope = appScope,
            prefs = object : no.mummi.samling.update.UpdatePrefs {
                override var lastCheck: Long
                    get() = prefs.getLong("last_check", 0)
                    set(v) { prefs.edit().putLong("last_check", v).apply() }
            },
        )
    }
    /** The weekly look at Moomin Arabia's shop for items the catalog does not have yet. */
    val catalogUpdates: no.mummi.samling.work.CatalogUpdates by lazy { no.mummi.samling.work.CatalogUpdates(this, catalog) }
    val recognizer: Recognizer by lazy { Recognizer(photoStore, settings, catalog) }
    val priceEstimator: PriceEstimator by lazy { PriceEstimator(settings, catalog) }
    val priceLookup: no.mummi.samling.ai.PriceLookup by lazy { no.mummi.samling.ai.PriceLookup(priceEstimator, db.basePriceDao(), catalog) }
    val priceQueue: no.mummi.samling.work.PriceQueue by lazy {
        no.mummi.samling.work.PriceQueue(this).also { it.appVisible = { startedActivities > 0 } }
    }

    /** Activities on screen; the "prices checked" notification is skipped while the app is in view. */
    @Volatile private var startedActivities = 0

    /** Shared catalog prices: the wishlist's price guide. */
    val basePrices: kotlinx.coroutines.flow.Flow<List<no.mummi.samling.data.BasePrice>> get() = db.basePriceDao().observeAll()

    /**
     * Queues the shared catalog price for wishlist entries: those without one ([onlyMissing]), or also those older
     * than a month. Only catalog wishes (not the user's own entries or sets) have one.
     */
    suspend fun queuePriceGuides(onlyMissing: Boolean, ids: Set<String>? = null) {
        if (settings.apiKey() == null) return
        val now = System.currentTimeMillis()
        val keys = repository.wishlist().first()
            .filter { ids == null || it.id in ids }
            .mapNotNull { w -> catalog.find(w.catalogId)?.takeIf { !it.custom && w.category != no.mummi.samling.data.Category.Sett }?.let { it.id to w.category } }
            .filter { (catalogId, category) ->
                val stored = db.basePriceDao().get(catalogId, category.name)
                stored == null || (!onlyMissing && !stored.isFresh(now)) ||
                    // "nothing found" by an older search is tried again
                    (stored.lowNok == null && stored.highNok == null && stored.checkedAt < no.mummi.samling.ai.PriceSearch.since)
            }
        if (keys.isNotEmpty()) priceQueue.enqueueBases(keys)
    }

    override fun onCreate() {
        super.onCreate()
        // the first start with a new price search: "nothing found" from the old one is tried again
        getSharedPreferences("price_search", MODE_PRIVATE).let { p ->
            if (p.getInt("version", 0) < no.mummi.samling.ai.PriceSearch.VERSION) {
                p.edit().putInt("version", no.mummi.samling.ai.PriceSearch.VERSION).putLong("since", System.currentTimeMillis()).apply()
            }
            no.mummi.samling.ai.PriceSearch.since = p.getLong("since", 0L)
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: android.app.Activity) { startedActivities++ }
            override fun onActivityStopped(activity: android.app.Activity) { startedActivities-- }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        // A new item in the collection gets a price check by itself, in the background. The short wait lets
        // the photo scan fill in sticker, hang tag and stamps first.
        repository.onAddedToCollection = { id ->
            if (settings.apiKey() != null) appScope.launch { runCatching { priceQueue.enqueue(listOf(id), delayMs = 60_000) } }
        }
        repository.onAddedToWishlist = { id -> appScope.launch { runCatching { queuePriceGuides(onlyMissing = true, ids = setOf(id)) } } }
        // A fresh process has no edit in flight, so photos nothing refers to are leftovers.
        CoroutineScope(Dispatchers.IO).launch {
            // items found in the shop by earlier weekly checks (before linking, so typed names can find them)
            runCatching { catalogUpdates.load() }
            runCatching { catalogUpdates.schedule() }
            runCatching { photoStore.sweep(repository.referencedPhotos()) }
            runCatching { repository.removeEmptyPricePoints() }
            // A new catalog (for example the pitchers in version 2) links items typed in by name before it existed.
            runCatching {
                val prefs = getSharedPreferences("catalog", MODE_PRIVATE)
                if (prefs.getInt("linked_version", 1) < catalog.version) {
                    val n = repository.linkToCatalog()
                    android.util.Log.i("Catalog", "Linked $n items to catalog version ${catalog.version}")
                    prefs.edit().putInt("linked_version", catalog.version).apply()
                }
            }
            // Items the user added to the catalog become catalog entries (and follow the sync like any item).
            launch {
                repository.catalogSources().collect { list ->
                    catalog.setCustom(list.map { item ->
                        item.toCatalogEntry(item.motifPhotoPath?.let { photoStore.file(it) }?.takeIf { it.isFile }?.let { "file://" + it.absolutePath })
                    })
                }
            }
            // Wishes from the catalog get a price guide (the shared catalog price) once; refreshed when the list is shared.
            runCatching { queuePriceGuides(onlyMissing = true) }
            sharing.start()
            runCatching { autoBackup.runIfDue() }
            updates.checkIfDue()
        }
    }
}
