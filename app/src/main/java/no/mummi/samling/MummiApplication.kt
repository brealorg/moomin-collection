package no.mummi.samling

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    val recognizer: Recognizer by lazy { Recognizer(photoStore, settings, catalog) }
    val priceEstimator: PriceEstimator by lazy { PriceEstimator(settings, catalog) }

    override fun onCreate() {
        super.onCreate()
        // A fresh process has no edit in flight, so photos nothing refers to are leftovers.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { photoStore.sweep(repository.referencedPhotos()) }
            runCatching { repository.removeEmptyPricePoints() }
            // Items the user added to the catalog become catalog entries (and follow the sync like any item).
            launch {
                repository.catalogSources().collect { list ->
                    catalog.setCustom(list.map { item ->
                        item.toCatalogEntry(item.motifPhotoPath?.let { photoStore.file(it) }?.takeIf { it.isFile }?.let { "file://" + it.absolutePath })
                    })
                }
            }
            sharing.start()
            runCatching { autoBackup.runIfDue() }
            updates.checkIfDue()
        }
    }
}
