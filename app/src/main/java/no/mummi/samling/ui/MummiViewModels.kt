package no.mummi.samling.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.net.Uri
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import no.mummi.samling.MummiApplication
import no.mummi.samling.ai.MotifResult
import no.mummi.samling.ai.PriceEstimate
import no.mummi.samling.work.PriceJob
import no.mummi.samling.work.PriceOutcome
import no.mummi.samling.work.PriceQueue
import no.mummi.samling.ai.RecognitionException
import no.mummi.samling.ai.Recognizer
import no.mummi.samling.data.Catalog
import no.mummi.samling.data.Search
import no.mummi.samling.data.isNew
import no.mummi.samling.data.matchByName
import no.mummi.samling.data.CatalogEntry
import no.mummi.samling.data.ProgressGroup
import no.mummi.samling.data.Status
import no.mummi.samling.data.buildGroups
import no.mummi.samling.data.MarketChange
import no.mummi.samling.data.marketChange
import no.mummi.samling.data.Settings
import no.mummi.samling.data.CollectionSort
import no.mummi.samling.R
import no.mummi.samling.data.Category
import no.mummi.samling.data.yearsText
import no.mummi.samling.data.CollectionItem
import no.mummi.samling.data.CollectionRepository
import no.mummi.samling.data.Condition
import no.mummi.samling.data.PhotoKind
import no.mummi.samling.data.PhotoStore
import no.mummi.samling.data.PricePoint
import no.mummi.samling.data.Season
import no.mummi.samling.data.setCatalogIds
import no.mummi.samling.data.setParts
import no.mummi.samling.data.pieces
import no.mummi.samling.data.kindIn
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.CreationExtras.Key
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY

enum class CollectionFilter { Alle, Kopper, Mini, Boller, Tallerkener, Kanner, Sett, Sesong, Annet, IkkeKoblet }

class CollectionViewModel(
    repo: CollectionRepository,
    val catalog: Catalog,
    val settings: Settings,
    private val sharing: no.mummi.samling.sync.SharingManager,
) : ViewModel() {
    /** Pull to refresh: the spinner shows while this is true. */
    val refreshing = MutableStateFlow(false)
    /** Result of the last pull to refresh, shown once as a snackbar: true = up to date. */
    val refreshResult = kotlinx.coroutines.channels.Channel<Boolean>(kotlinx.coroutines.channels.Channel.CONFLATED)

    fun refresh() {
        if (refreshing.value) return
        refreshing.value = true
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val ok = kotlinx.coroutines.withTimeoutOrNull(15_000) { runCatching { sharing.refresh() }.getOrDefault(false) } ?: false
            // Long enough that the spinner is seen, also when there is nothing to sync.
            (600 - (System.currentTimeMillis() - started)).takeIf { it > 0 }?.let { kotlinx.coroutines.delay(it) }
            refreshing.value = false
            refreshResult.trySend(ok)
        }
    }

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(CollectionFilter.Alle)

    /** itemId -> midpoint of its latest price estimate, shown at the end of each list row. */
    val prices: StateFlow<Map<String, Int>> = repo.allPricePoints().map { points ->
        points.groupBy { it.itemId }.mapNotNull { (id, list) -> PriceEstimate.fromPoint(list.maxBy { it.checkedAt }).midNok?.let { id to it } }.toMap()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * The rows to show. Under a kind filter (Mini mugs, Mugs …) each piece inside a set of that kind shows as its own
     * row, so the four mini mugs of a set appear among the mini mugs; "All" and "Sets" keep the set as one row.
     */
    val items: StateFlow<List<CollectionRow>?> =
        combine(repo.collection(), query, filter, settings.collectionSort) { all, q, f, sort ->
            // the item's own words plus every name of the catalog entries it (or a piece in it) is linked to,
            // so "Ferieklar" or "Lomakuumetta" finds the Holiday Rush mug
            fun catalogTexts(vararg ids: String?) = ids.flatMap { id -> catalog.find(id)?.let(catalog::searchTexts).orEmpty() }
            fun matches(vararg texts: String?) = Search.matches(q, texts.asIterable())
            val kind: Category? = when (f) {
                CollectionFilter.Kopper -> Category.Kopp
                CollectionFilter.Mini -> Category.MiniKopp
                CollectionFilter.Boller -> Category.Bolle
                CollectionFilter.Tallerkener -> Category.Tallerken
                CollectionFilter.Kanner -> Category.Kanne
                CollectionFilter.Annet -> Category.Annet
                else -> null
            }
            all.flatMap { item ->
                val own = when (f) {
                    CollectionFilter.Alle -> true
                    CollectionFilter.Sesong -> item.season != null
                    CollectionFilter.Sett -> item.category == Category.Sett
                    CollectionFilter.IkkeKoblet -> isUnmatched(item)
                    else -> item.category == kind
                }
                val parts = item.setParts()
                buildList {
                    // a set is also found by the names of the pieces in it
                    if (own && matches(item.name, item.series, item.designer, *parts.map { it.name }.toTypedArray(),
                            *catalogTexts(item.catalogId, *parts.map { it.catalogId }.toTypedArray()).toTypedArray())) {
                        add(CollectionRow(item, pieces = parts.size.takeIf { it > 1 }))
                    }
                    if (kind != null) parts.forEachIndexed { i, part ->
                        if (part.kindIn(catalog) == kind && matches(part.name, item.name, *catalogTexts(part.catalogId, item.catalogId).toTypedArray())) {
                            add(
                                CollectionRow(
                                    // the piece's own catalog picture; a piece without one shows the set's picture (own photo or the box)
                                    if (part.catalogId != null) item.copy(name = part.name, catalogId = part.catalogId, category = kind, motifPhotoPath = null)
                                    else item.copy(name = part.name),
                                    inSet = item.name, key = "${item.id}#$i",
                                )
                            )
                        }
                    }
                }
            }.let { rows ->
                // the list comes from the database sorted by name; sortedBy keeps that order among equal keys
                when (sort) {
                    CollectionSort.Name -> rows
                    CollectionSort.RecentlyAdded -> rows.sortedByDescending { it.item.createdAt }
                    // oldest first; items without a known year go last
                    CollectionSort.Year -> rows.sortedBy { firstYear(it.item) ?: Int.MAX_VALUE }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The first year the item was made: the catalog's start year when linked, else the year the user entered. */
    private fun firstYear(item: CollectionItem): Int? = catalog.find(item.catalogId)?.year ?: item.year

    /**
     * Not linked to anything in the catalog, so it has no catalog picture or facts. A set counts as matched when it
     * is linked itself or every piece in it is.
     */
    private fun isUnmatched(item: CollectionItem): Boolean {
        if (catalog.find(item.catalogId) != null) return false
        val parts = item.setParts()
        return parts.isEmpty() || parts.any { catalog.find(it.catalogId) == null }
    }
}

/**
 * One row in the collection: an item, or a piece inside a set ([inSet] = the set's name; [item] then carries the
 * piece's name and picture but the set's id, so tapping it opens the set). [pieces] is shown for a set of several.
 */
data class CollectionRow(val item: CollectionItem, val inSet: String? = null, val pieces: Int? = null, val key: String = item.id)

class DetailViewModel(
    private val repo: CollectionRepository,
    val catalog: Catalog,
    private val queue: PriceQueue,
    val settings: Settings,
    handle: SavedStateHandle,
) : ViewModel() {
    private val id: String = checkNotNull(handle["id"])
    val item: StateFlow<CollectionItem?> =
        repo.item(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Every dated estimate for this item, oldest first. */
    val points: StateFlow<List<PricePoint>> =
        repo.pricePoints(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Whether a price check for this item is waiting or running in the background. */
    val priceJob: StateFlow<PriceJob> = queue.job(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PriceJob.None)
    /** Why the last check gave no price (error or nothing found); null after a price was saved. */
    val priceOutcome: StateFlow<PriceOutcome?> = queue.outcomes.map { it[id] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Queues a price check; it runs in the background and the result shows up here when it is saved. */
    fun estimate() { viewModelScope.launch { queue.enqueue(listOf(id), retry = true) } }

    /** Not in the catalog: make this item a catalog entry of its own. */
    fun addToCatalog() { viewModelScope.launch { repo.addToCatalog(id) } }
    fun removeFromCatalog() { viewModelScope.launch { repo.removeFromCatalog(id) } }
    /** Wrong catalog match: point the item at another entry (null removes the link). */
    fun relink(entry: CatalogEntry?) { viewModelScope.launch { repo.relink(id, entry) } }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        repo.delete(id)
        onDone()
    }
}

/** Editable form state. Kept in the ViewModel so it survives a trip to the camera. */
data class FormState(
    val base: CollectionItem,
    val name: String,
    val category: Category,
    val series: String,
    val year: String,
    val season: Season?,
    val designer: String,
    val motifSource: String,
    val condition: Condition?,
    val originalBox: Boolean,
    val originalSticker: Boolean = false,
    val hangTag: Boolean = false,
    val sealed: Boolean = false,
    val parts: List<no.mummi.samling.data.SetPart> = emptyList(),
    val price: String,
    val value: String,
    val note: String,
    val motifPhoto: String?,
    val motifBackPhoto: String? = null,
    val bottomPhoto: String?,
    val stampInfo: String? = null,
) {
    fun toItem() = base.copy(
        name = name.trim(),
        category = category,
        series = series.trim().ifEmpty { null },
        year = year.toIntOrNull(),
        season = season,
        designer = designer.trim().ifEmpty { null },
        motifSource = motifSource.trim().ifEmpty { null },
        condition = condition,
        originalBox = originalBox,
        originalSticker = originalSticker,
        hangTag = hangTag,
        sealed = sealed,
        setContents = if (category == Category.Sett) no.mummi.samling.data.SetParts.encode(parts) else null,
        purchasePriceNok = price.toIntOrNull(),
        ownValueNok = value.toIntOrNull(),
        note = note.trim().ifEmpty { null },
        motifPhotoPath = motifPhoto,
        motifBackPhotoPath = motifBackPhoto,
        bottomPhotoPath = bottomPhoto,
        stampInfo = if (bottomPhoto == null) null else stampInfo,
    )

    companion object {
        fun from(item: CollectionItem) = FormState(
            base = item,
            name = item.name,
            category = item.category,
            series = item.series.orEmpty(),
            year = item.year?.toString().orEmpty(),
            season = item.season,
            designer = item.designer.orEmpty(),
            motifSource = item.motifSource.orEmpty(),
            condition = item.condition,
            originalBox = item.originalBox,
            originalSticker = item.originalSticker,
            hangTag = item.hangTag,
            sealed = item.sealed,
            parts = no.mummi.samling.data.SetParts.decode(item.setContents),
            price = item.purchasePriceNok?.toString().orEmpty(),
            value = item.ownValueNok?.toString().orEmpty(),
            note = item.note.orEmpty(),
            motifPhoto = item.motifPhotoPath,
            motifBackPhoto = item.motifBackPhotoPath,
            bottomPhoto = item.bottomPhotoPath,
            stampInfo = item.stampInfo,
        )
    }
}

class EditViewModel(
    private val repo: CollectionRepository,
    private val photos: PhotoStore,
    private val recognizer: Recognizer,
    val catalog: Catalog,
    val settings: Settings,
    private val handle: SavedStateHandle,
) : ViewModel() {
    private val id: String? = handle["id"]
    val isNew = id == null

    /** Null until loaded. */
    val draft = MutableStateFlow<FormState?>(null)
    private var saved = false

    /** State of the stamp reading in the form. */
    val stampBusy = MutableStateFlow(false)
    val stampError = MutableStateFlow<RecognitionException.Kind?>(null)

    init {
        viewModelScope.launch {
            val base = id?.let { repo.get(it) } ?: CollectionItem(name = "")
            // A new item can arrive with a photo already taken (camera -> new item).
            draft.value = FormState.from(base).let { f ->
                if (!isNew) return@let f
                val entry = catalog.find(handle["catalog"])
                f.copy(
                    motifPhoto = handle["motif"] ?: f.motifPhoto,
                    motifBackPhoto = handle["motifBack"] ?: f.motifBackPhoto,
                    bottomPhoto = handle["bottom"] ?: f.bottomPhoto,
                    name = entry?.name ?: handle["name"] ?: f.name,
                    // The recognised shape wins: a plate with a mug's illustration is a plate, linked to that mug.
                    category = handle.get<String>("type")?.let { t -> Category.entries.firstOrNull { it.name == t } }
                        ?: entry?.category ?: f.category,
                    series = entry?.series ?: f.series,
                    year = entry?.year?.toString() ?: f.year,
                    season = entry?.season ?: f.season,
                    designer = entry?.designer ?: f.designer,
                    motifSource = entry?.motifSource ?: f.motifSource,
                    base = f.base.copy(catalogId = entry?.id),
                    // Seen by the scan; the user can still switch them off.
                    originalSticker = handle.get<String>("sticker") == "1" || f.originalSticker,
                    hangTag = handle.get<String>("hangTag") == "1" || f.hangTag,
                    sealed = handle.get<String>("sealed") == "1" || f.sealed,
                    parts = no.mummi.samling.data.SetParts.decode(handle.get<String>("parts")).ifEmpty { f.parts },
                )
            }
            // A bottom photo that came with a new item is read right away.
            if (isNew && draft.value?.bottomPhoto != null && draft.value?.stampInfo == null) readStamp()
        }
    }

    fun update(transform: (FormState) -> FormState) = draft.update { it?.let(transform) }

    /**
     * For a mini mug, bowl or plate: the mug whose illustration it carries. Its facts fill in where the
     * form is still empty (what the user typed is kept); null removes the link again.
     */
    fun linkMug(entry: CatalogEntry?) = update { f ->
        if (entry == null) return@update f.copy(base = f.base.copy(catalogId = null))
        f.copy(
            base = f.base.copy(catalogId = entry.id),
            name = f.name.ifBlank { entry.name },
            series = f.series.ifBlank { entry.series.orEmpty() },
            year = f.year.ifBlank { entry.year?.toString().orEmpty() },
            season = f.season ?: entry.season,
            designer = f.designer.ifBlank { entry.designer.orEmpty() },
            motifSource = f.motifSource.ifBlank { entry.motifSource.orEmpty() },
        )
    }


    /** The stamp reading in progress; a new bottom photo cancels it, so an old reading never lands on a new photo. */
    private var stampJob: kotlinx.coroutines.Job? = null

    fun readStamp() {
        val photo = draft.value?.bottomPhoto ?: return
        if (!settings.hasKey.value) return
        if (stampBusy.value && stampJob?.isActive == true) return
        stampJob = viewModelScope.launch {
            stampBusy.value = true
            stampError.value = null
            try {
                val reading = recognizer.readStamp(photo)
                // only if the bottom photo is still the one that was read
                update { if (it.bottomPhoto == photo) it.copy(stampInfo = reading.toJson()) else it }
            } catch (e: RecognitionException) {
                if (draft.value?.bottomPhoto == photo) stampError.value = e.kind
            } finally {
                if (stampJob == coroutineContext[kotlinx.coroutines.Job]) stampBusy.value = false
            }
        }
    }

    fun setPhoto(kind: PhotoKind, name: String?) {
        if (kind == PhotoKind.Bottom && name != draft.value?.bottomPhoto) {
            stampJob?.cancel(); stampJob = null; stampBusy.value = false; stampError.value = null
        }
        setPhotoInDraft(kind, name)
    }

    private fun setPhotoInDraft(kind: PhotoKind, name: String?) = update {
        val (old, baseOld) = when (kind) {
            PhotoKind.Motif -> it.motifPhoto to it.base.motifPhotoPath
            PhotoKind.MotifBack -> it.motifBackPhoto to it.base.motifBackPhotoPath
            PhotoKind.Bottom -> it.bottomPhoto to it.base.bottomPhotoPath
        }
        // A photo taken during this edit and then replaced is never referenced again.
        if (old != null && old != name && old != baseOld) photos.delete(old)
        when (kind) {
            PhotoKind.Motif -> it.copy(motifPhoto = name)
            PhotoKind.MotifBack -> it.copy(motifBackPhoto = name)
            PhotoKind.Bottom -> it.copy(bottomPhoto = name, stampInfo = null) // old reading no longer matches
        }
    }

    /** Fires once when a picked picture could not be opened or decoded; the screen shows a message. */
    val photoFailed = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    fun importPhoto(kind: PhotoKind, uri: Uri) = viewModelScope.launch {
        // a cloud photo that cannot be opened, or a format the phone cannot decode
        runCatching { photos.import(uri) }
            .onSuccess { setPhotoAndRead(kind, it) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; photoFailed.trySend(Unit) }
    }

    /** Sets a photo; a new bottom photo is read automatically (when an API key is saved). */
    fun setPhotoAndRead(kind: PhotoKind, name: String?) {
        setPhoto(kind, name)
        if (kind == PhotoKind.Bottom && name != null) readStamp()
    }

    /** Set when a new item is the same catalog mug as one already in the collection; the screen asks first. */
    val duplicateOf = MutableStateFlow<String?>(null)

    /** True while a save runs: a second tap on Save is ignored (it would close two screens). */
    val saving = MutableStateFlow(false)

    fun save(onDone: () -> Unit, allowDuplicate: Boolean = false) {
        if (saving.value || saved) return
        saving.value = true
        viewModelScope.launch {
            try { doSave(onDone, allowDuplicate) } finally { saving.value = false }
        }
    }

    private suspend fun doSave(onDone: () -> Unit, allowDuplicate: Boolean) {
        val form = draft.value ?: return
        val item = form.toItem()
        if (isNew && !allowDuplicate && item.status == Status.Samling) {
            val catalogId = item.catalogId ?: catalog.matchByName(item.name, item.category)?.id
            if (catalogId != null && repo.ownedCopies(catalogId, item.category).isNotEmpty()) {
                duplicateOf.value = item.name
                return
            }
        }
        repo.save(item)
        saved = true
        // Drop files that were replaced or removed.
        listOf(form.base.motifPhotoPath, form.base.motifBackPhotoPath, form.base.bottomPhotoPath)
            .filter { it != null && it != form.motifPhoto && it != form.motifBackPhoto && it != form.bottomPhoto }
            .forEach(photos::delete)
        onDone()
    }

    override fun onCleared() {
        // Left without saving: remove photos taken during this edit.
        val form = draft.value ?: return
        if (!saved) {
            listOf(form.motifPhoto, form.motifBackPhoto, form.bottomPhoto)
                .filter {
                    it != null && it != form.base.motifPhotoPath &&
                        it != form.base.motifBackPhotoPath && it != form.base.bottomPhotoPath
                }
                .forEach(photos::delete)
        }
    }

    companion object {
        const val KEY_MOTIF_RESULT = "photo_motif"
        const val KEY_MOTIF_BACK_RESULT = "photo_motif_back"
        const val KEY_BOTTOM_RESULT = "photo_bottom"
    }
}

/** Motif recognition for a just-taken photo, optionally with a photo of the other side. */
class RecognitionViewModel(
    private val recognizer: Recognizer,
    private val photos: PhotoStore,
    val catalog: Catalog,
    private val stats: no.mummi.samling.data.RecognitionStats,
    handle: SavedStateHandle,
) : ViewModel() {
    val photo: String = checkNotNull(handle["photo"])
    /** Bottom photo taken in the guided camera run; read after the item is created. */
    val bottom: String? = handle["bottom"]
    /** Set when the photos belong to an existing item that is being re-read; they must never be deleted here. */
    val forItem: String? = handle["item"]

    sealed interface State {
        data object Loading : State
        data class Done(val result: MotifResult) : State
        data class Failed(val kind: RecognitionException.Kind) : State
    }

    val state = MutableStateFlow<State>(State.Loading)
    /** Index into the candidate list the user picked (0 = best match). */
    val selected = MutableStateFlow(0)
    /** Photo of the other side; improves the match because the sides often differ. */
    val second = MutableStateFlow<String?>(handle["second"])
    private var handedOver = false

    init { run() }

    /** The user's final answer: one of the suggestions (by index), or null for "add it myself". */
    fun recordOutcome(picked: Int?) = stats.record(picked)

    fun run() = viewModelScope.launch {
        state.value = State.Loading
        selected.value = 0
        state.value = try {
            State.Done(recognizer.recognizeMotif(listOfNotNull(photo, second.value, bottom)))
        } catch (e: RecognitionException) {
            State.Failed(e.kind)
        }
    }

    fun addSecondSide(name: String) {
        photos.delete(second.value)
        second.value = name
        run()
    }

    /** The photos now belong to the new item; do not delete them. */
    fun handOver() { handedOver = true }
    val isHandedOver: Boolean get() = handedOver

    override fun onCleared() {
        if (!handedOver && forItem == null) {
            photos.delete(photo)
            photos.delete(second.value)
            photos.delete(bottom)
        }
    }
}

/** Result of a backup action, shown to the user when it finishes. */
sealed interface BackupResult {
    data class Exported(val items: Int, val photos: Int) : BackupResult
    data object CsvExported : BackupResult
    data class Restored(val added: Int, val updated: Int, val unchanged: Int, val photos: Int) : BackupResult
    data class Failed(val reason: String?) : BackupResult
}

class SettingsViewModel(
    val settings: Settings,
    private val backup: no.mummi.samling.data.Backup,
    private val catalog: Catalog,
    val sharing: no.mummi.samling.sync.SharingManager,
    val updates: no.mummi.samling.update.UpdateManager,
    private val autoBackup: no.mummi.samling.data.AutoBackup,
    stats: no.mummi.samling.data.RecognitionStats,
    private val catalogUpdates: no.mummi.samling.work.CatalogUpdates,
) : ViewModel() {
    val catalogUpdate = catalogUpdates.state
    fun checkCatalogNow() { viewModelScope.launch { catalogUpdates.check(notify = false) } }
    val recognition = stats.counts
    val auto = autoBackup.state
    fun chooseBackupFolder(tree: Uri) { viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { autoBackup.setFolder(tree) } }
    fun backupNow() { viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { autoBackup.runNow() } }
    fun turnOffAutoBackup() = autoBackup.turnOff()
    val busy = MutableStateFlow(false)
    val result = MutableStateFlow<BackupResult?>(null)

    private fun run(block: suspend () -> BackupResult) {
        if (busy.value) return
        busy.value = true
        // zipping every photo and copying through the file picker's provider must not block the screen
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            result.value = try { block() } catch (e: Exception) {
                BackupResult.Failed((e as? no.mummi.samling.data.BackupException)?.message)
            } finally { busy.value = false }
        }
    }

    fun exportZip(resolver: android.content.ContentResolver, uri: Uri) = run {
        val out = resolver.openOutputStream(uri) ?: error("Cannot open $uri")
        val s = out.use { backup.exportZip(it) }
        BackupResult.Exported(s.items, s.photos)
    }

    fun exportCsv(resolver: android.content.ContentResolver, uri: Uri, headers: List<String>, text: no.mummi.samling.data.CsvText) = run {
        val out = resolver.openOutputStream(uri) ?: error("Cannot open $uri")
        out.use { backup.exportCsv(it, catalog, headers, text) }
        BackupResult.CsvExported
    }

    fun restore(resolver: android.content.ContentResolver, uri: Uri) = run {
        val input = resolver.openInputStream(uri) ?: error("Cannot open $uri")
        val s = input.use { backup.importZip(it) }
        sharing.resync() // restored items are sent to the shared collection too
        BackupResult.Restored(s.added, s.updated, s.unchanged, s.photos)
    }

    fun dismissResult() { result.value = null }
}

data class OverviewState(
    val itemCount: Int,
    val cupCount: Int,
    val totalValueNok: Long,
    val groups: List<ProgressGroup>,
    val wishIds: Set<String>,
    /** catalogId -> the user's own Side 1 photo, shown instead of the catalog picture. */
    val ownPhotos: Map<String, String>,
    /** Sum of the latest web-search estimate (midpoint) of each item that has one. Separate from the user's own value. */
    val marketValueNok: Long,
    val estimatedCount: Int,
    /** Items in the collection, a set counted once (as [estimatedCount] counts them). */
    val ownedCount: Int,
    /** Collection items that still have no estimate. */
    val missingEstimateIds: List<String>,
    /** id -> name of the items in [missingEstimateIds], to say which ones found no price. */
    val missingNames: Map<String, String>,
    /** Change since the previous lookup, for items looked up at least twice. */
    val marketChange: MarketChange?,
)

class OverviewViewModel(
    private val repo: CollectionRepository,
    val catalog: Catalog,
    private val queue: PriceQueue,
    val settings: Settings,
) : ViewModel() {
    val state: StateFlow<OverviewState?> = combine(repo.collection(), repo.wishlist(), repo.allPricePoints()) { owned, wished, points ->
        val latest = points.groupBy { it.itemId }.mapValues { (_, list) -> list.maxBy { it.checkedAt } }
        val ownedIds = owned.map { it.id }.toSet()
        val mids = owned.mapNotNull { i -> latest[i.id]?.let { PriceEstimate.fromPoint(it).midNok }?.let { i.id to it } }.toMap()
        OverviewState(
            // A set counts each piece in it: a box of four mini mugs is four.
            itemCount = owned.sumOf { it.pieces() },
            cupCount = owned.count { it.category == Category.Kopp } +
                owned.sumOf { set -> set.setParts().count { it.kindIn(catalog) == Category.Kopp } },
            totalValueNok = owned.sumOf { (it.ownValueNok ?: 0).toLong() },
            // Only mugs count towards the series and decades: a bowl or plate is not the mug it is based on.
            groups = buildGroups(catalog, owned.filter { it.category == Category.Kopp }.mapNotNull { it.catalogId }.toSet() + owned.flatMap { it.setCatalogIds(catalog) }),
            wishIds = wished.mapNotNull { it.catalogId }.toSet(),
            ownPhotos = owned.filter { it.category == Category.Kopp }
                .mapNotNull { i -> i.catalogId?.let { c -> i.motifPhotoPath?.let { c to it } } }.toMap(),
            marketValueNok = mids.values.sumOf { it.toLong() },
            estimatedCount = mids.size,
            ownedCount = owned.size,
            missingEstimateIds = owned.filter { it.id !in latest }.map { it.id },
            missingNames = owned.filter { it.id !in latest }.associate { it.id to it.name },
            marketChange = marketChange(points.filter { it.itemId in ownedIds }),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Price checks still waiting or running in the background (0 = idle). */
    val pending: StateFlow<Int> = queue.pending.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val outcomes: StateFlow<Map<String, PriceOutcome>> = queue.outcomes

    fun toggleWish(entry: CatalogEntry) { viewModelScope.launch { repo.toggleWish(entry) } }

    /** Queues every item that has no estimate yet; they are checked in the background, a few at a time. */
    fun estimateAll(ids: List<String>) { viewModelScope.launch { queue.enqueue(ids, retry = true) } }

    fun cancelBulk() { queue.cancelAll() }
}

class CatalogViewModel(private val repo: CollectionRepository, val catalog: Catalog) : ViewModel() {
    val query = MutableStateFlow("")
    // Owned = an item of the same kind as the catalog entry (a plate that only borrows a mug's illustration does not count).
    private fun ownsEntry(i: CollectionItem) = i.catalogId != null && catalog.find(i.catalogId)?.category == i.category
    val ownedIds: StateFlow<Set<String>> = repo.collection()
        .map { list -> list.filter(::ownsEntry).mapNotNull { it.catalogId }.toSet() + list.flatMap { it.setCatalogIds(catalog) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val wishIds: StateFlow<Set<String>> = repo.wishlist()
        .map { list -> list.mapNotNull { it.catalogId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val ownPhotos: StateFlow<Map<String, String>> = repo.collection()
        .map { list -> list.filter(::ownsEntry).mapNotNull { i -> i.catalogId?.let { c -> i.motifPhotoPath?.let { c to it } } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Null = all kinds. */
    val kind = MutableStateFlow<Category?>(null)
    /** Only the entries the weekly shop check added. */
    val newOnly = MutableStateFlow(false)
    val hasNew: StateFlow<Boolean> = catalog.fetched.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), catalog.fetched.value.isNotEmpty())

    val entries: StateFlow<List<CatalogEntry>> = combine(query, kind, newOnly, catalog.custom, catalog.fetched) { q, k, n, _, _ ->
            catalog.entries.filter { e ->
                (k == null || e.category == k) && (!n || e.isNew) &&
                    // names in every language, the maker and the series, so "porsgrund" finds that whole line
                    catalog.matches(e, q)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), catalog.entries)

    fun toggleWish(entry: CatalogEntry) { viewModelScope.launch { repo.toggleWish(entry) } }
    /** Entries being added right now: a quick second tap on + (before the row shows it as owned) is ignored. */
    private val adding = mutableSetOf<String>()
    fun addToCollection(entry: CatalogEntry) {
        if (!adding.add(entry.id)) return
        viewModelScope.launch { try { repo.addFromCatalog(entry, Status.Samling) } finally { adding.remove(entry.id) } }
    }
}

class CatalogDetailViewModel(
    private val repo: CollectionRepository,
    val catalog: Catalog,
    handle: SavedStateHandle,
) : ViewModel() {
    val entry: CatalogEntry? = catalog.find(handle["id"])

    /** The user's own item for this catalog entry, if they have one. */
    val ownedItem: StateFlow<CollectionItem?> = repo.collection()
        .map { list ->
            list.firstOrNull { it.catalogId == entry?.id && it.category == entry?.category }
                ?: list.firstOrNull { entry != null && entry.id in it.setCatalogIds(catalog) } // inside a set
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val wished: StateFlow<Boolean> = repo.wishlist()
        .map { list -> list.any { it.catalogId == entry?.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleWish() { entry?.let { e -> viewModelScope.launch { repo.toggleWish(e) } } }
    fun addToCollection() { entry?.let { e -> viewModelScope.launch { repo.addFromCatalog(e, Status.Samling) } } }
}

class WishlistViewModel(
    private val repo: CollectionRepository,
    val catalog: Catalog,
    private val photoStore: no.mummi.samling.data.PhotoStore,
    private val settings: Settings,
    basePrices: kotlinx.coroutines.flow.Flow<List<no.mummi.samling.data.BasePrice>>,
    private val refreshGuides: suspend () -> Unit,
) : ViewModel() {
    val items: StateFlow<List<CollectionItem>?> = repo.wishlist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** "catalogId|Category" -> the shared catalog price, shown as a rough used price under each wish. */
    val prices: StateFlow<Map<String, no.mummi.samling.data.BasePrice>> = basePrices
        .map { list -> list.associateBy { it.catalogId + "|" + it.category } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Last choice for "include what I already have" on the shared list. */
    val includeOwned = MutableStateFlow(true)

    /** Writes the wishlist PDF into the cache (shared through FileProvider). [res] carries the app's language. */
    suspend fun writeSheet(res: android.content.res.Resources, assets: android.content.res.AssetManager, cacheDir: java.io.File): java.io.File =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val sheet = no.mummi.samling.ui.share.WishSheet(res, catalog, photoStore, assets)
            val (wishes, owned) = sheet.entries(
                repo.wishlist().first(), repo.collection().first(), prices.value.values.toList(), includeOwned.value,
            )
            val title = settings.userName.value?.let { res.getString(R.string.wish_sheet_title_named, it) } ?: res.getString(R.string.wish_sheet_title)
            val file = java.io.File(cacheDir, "share/" + res.getString(R.string.wish_sheet_file) + ".pdf")
            sheet.write(file, title, wishes, owned)
            // Old price guides are fetched again in the background, so the next sheet is up to date.
            runCatching { refreshGuides() }
            file
        }

    /** The plain-text list, with what the collector already has when [includeOwned] is on. */
    suspend fun text(res: android.content.res.Resources): String {
        fun years(i: CollectionItem) = catalog.find(i.catalogId)?.yearsText() ?: i.year?.toString()
        val wishes = repo.wishlist().first().joinToString("\n") { "• " + listOfNotNull(it.name, years(it)?.let { y -> "($y)" }).joinToString(" ") }
        val title = res.getString(R.string.wish_share_title)
        if (!includeOwned.value) return "$title\n\n$wishes"
        val owned = repo.collection().first().flatMap { i ->
            if (i.category == Category.Sett) no.mummi.samling.data.SetParts.decode(i.setContents).map { it.name } else listOf(i.name)
        }.distinct().sortedBy { it.lowercase() }.joinToString("\n") { "• $it" }
        return "$title\n\n$wishes\n\n${res.getString(R.string.wish_share_owned_text)}\n$owned"
    }

    fun addWish(name: String) { viewModelScope.launch { repo.addWish(name) } }
    fun markOwned(id: String) { viewModelScope.launch { repo.markOwned(id) } }
    fun remove(id: String) { viewModelScope.launch { repo.delete(id) } }
}

/** Walks through the collection one item at a time: confirm the type and that the catalog match is the right mug. */
class ReviewTypesViewModel(private val repo: CollectionRepository, val catalog: Catalog, private val settings: Settings) : ViewModel() {
    /** Null until loaded. Fixed when the screen opens, so the order does not jump while items change. */
    val queue = MutableStateFlow<List<CollectionItem>?>(null)
    val index = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            val reviewed = settings.typeReviewed()
            queue.value = repo.collection().first().filter { it.id !in reviewed }.sortedBy { it.name.lowercase() }
        }
    }

    private suspend fun refresh(id: String) {
        val fresh = repo.get(id) ?: return
        queue.update { q -> q?.map { if (it.id == id) fresh else it } }
    }

    /** Sets the type (also "keep as it is") and moves on. */
    fun choose(item: CollectionItem, category: Category) {
        // a double tap would skip the next item
        if (choosing) return
        choosing = true
        viewModelScope.launch {
            try {
                if (category != item.category) repo.setCategory(item.id, category)
                settings.markTypeReviewed(item.id)
                index.value++
            } finally { choosing = false }
        }
    }
    private var choosing = false

    /** Wrong match: point the item at another mug (null removes the link). Stays on the same item. */
    fun relink(item: CollectionItem, entry: CatalogEntry?) {
        viewModelScope.launch { repo.relink(item.id, entry); refresh(item.id) }
    }

    fun skip() { index.value++ }
    fun back() { if (index.value > 0) index.value-- }
}

class TrashViewModel(private val repo: CollectionRepository, val catalog: Catalog) : ViewModel() {
    val items: StateFlow<List<CollectionItem>?> = repo.deleted()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun restore(id: String) { viewModelScope.launch { repo.restore(id) } }
}

val MummiViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
    fun CreationExtras.app() = this[APPLICATION_KEY] as MummiApplication
    fun CreationExtras.repo() = app().repository
    initializer { CollectionViewModel(repo(), app().catalog, app().settings, app().sharing) }
    initializer { DetailViewModel(repo(), app().catalog, app().priceQueue, app().settings, createSavedStateHandle()) }
    initializer {
        EditViewModel(repo(), app().photoStore, app().recognizer, app().catalog, app().settings, createSavedStateHandle())
    }
    initializer { RecognitionViewModel(app().recognizer, app().photoStore, app().catalog, app().recognitionStats, createSavedStateHandle()) }
    initializer { SettingsViewModel(app().settings, app().backup, app().catalog, app().sharing, app().updates, app().autoBackup, app().recognitionStats, app().catalogUpdates) }
    initializer { OverviewViewModel(repo(), app().catalog, app().priceQueue, app().settings) }
    initializer { CatalogViewModel(repo(), app().catalog) }
    initializer { WishlistViewModel(repo(), app().catalog, app().photoStore, app().settings, app().basePrices) { app().queuePriceGuides(onlyMissing = false) } }
    initializer { TrashViewModel(repo(), app().catalog) }
    initializer { ReviewTypesViewModel(repo(), app().catalog, app().settings) }
    initializer { CatalogDetailViewModel(repo(), app().catalog, createSavedStateHandle()) }
}
