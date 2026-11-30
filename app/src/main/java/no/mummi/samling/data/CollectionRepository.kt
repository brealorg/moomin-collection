package no.mummi.samling.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import no.mummi.samling.sync.NoSync
import no.mummi.samling.sync.SyncHooks

/** Items are returned with catalog facts filled in for anything the user has not set themselves. */
object NoSyncHooksHolder { val none: SyncHooks = NoSync }

class CollectionRepository(
    private val dao: CollectionDao,
    private val priceDao: PricePointDao,
    private val catalog: Catalog,
    /** Name set in Settings; stamped on items this phone creates. */
    private val userName: () -> String? = { null },
) {
    /** Set when the collection is shared; every local write is then pushed to the shared copy. */
    @Volatile var sync: SyncHooks = NoSync

    /** Called with the id of an item this phone just put in the collection (the app queues a price check). */
    @Volatile var onAddedToCollection: (String) -> Unit = {}

    /** Called with the id of an item this phone just put on the wishlist (the app fetches its price guide). */
    @Volatile var onAddedToWishlist: (String) -> Unit = {}

    fun collection(): Flow<List<CollectionItem>> =
        dao.observeByStatus(Status.Samling).map { list -> list.map { it.withCatalog(catalog) } }

    fun item(id: String): Flow<CollectionItem?> = dao.observe(id).map { it?.withCatalog(catalog) }

    suspend fun get(id: String): CollectionItem? = dao.get(id)?.withCatalog(catalog)

    /**
     * The updatedAt for a change: now, but always later than the version it replaces. A phone whose clock runs a little
     * behind would otherwise stamp an edit as older than the shared copy, and the edit would be refused and lost.
     */
    private fun nextStamp(previous: Long?): Long = maxOf(System.currentTimeMillis(), (previous ?: 0L) + 1)

    suspend fun save(item: CollectionItem) {
        // Link to the catalog when the name matches exactly, so facts fill in automatically.
        val linked = if (item.catalogId == null) {
            catalog.matchByName(item.name, item.category)?.let { item.copy(catalogId = it.id) } ?: item
        } else item
        // Only a brand-new row gets the name: editing someone else's item must not take it over.
        val existing = dao.getRaw(linked.id)
        val isNew = existing == null
        val stamped = linked.copy(
            addedBy = if (isNew && linked.addedBy == null) userName() else linked.addedBy,
            updatedAt = nextStamp(existing?.updatedAt),
        )
        dao.upsert(stamped)
        sync.itemChanged(stamped.id)
        if (isNew && stamped.status == Status.Samling) onAddedToCollection(stamped.id)
        if (isNew && stamped.status == Status.Onske) onAddedToWishlist(stamped.id)
    }

    fun wishlist(): Flow<List<CollectionItem>> =
        dao.observeByStatus(Status.Onske).map { list -> list.map { it.withCatalog(catalog) } }

    /** Adds a catalog entry to the collection or the wishlist, without photos. */
    suspend fun addFromCatalog(entry: CatalogEntry, status: Status) {
        val item = CollectionItem(catalogId = entry.id, name = entry.name, category = entry.category, status = status, addedBy = userName())
        dao.upsert(item)
        sync.itemChanged(item.id)
        if (status == Status.Samling) onAddedToCollection(item.id) else onAddedToWishlist(item.id)
    }

    /** Wishlist heart: adds the entry to the wishlist, or removes it if it is already there. */
    suspend fun toggleWish(entry: CatalogEntry) {
        val existing = dao.getByCatalog(entry.id, Status.Onske)
        if (existing.isEmpty()) addFromCatalog(entry, Status.Onske)
        else existing.forEach { dao.softDelete(it.id, System.currentTimeMillis()); sync.itemChanged(it.id) }
    }

    /** Adds a free-text wish (something not in the catalog); an exact catalog name still links up by itself. */
    suspend fun addWish(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        // A typed wish has no type of its own: a name only one catalog entry has (any type) links it, type and all.
        val entry = catalog.matchByName(clean)?.takeIf { !it.custom }
        save(CollectionItem(name = clean, status = Status.Onske, catalogId = entry?.id, category = entry?.category ?: Category.Kopp))
    }

    /** Changes only the type; the rest of the stored row (not the catalog-filled copy) is kept as it is. */
    suspend fun setCategory(id: String, category: Category) {
        dao.getRaw(id)?.let { dao.upsert(it.copy(category = category, updatedAt = nextStamp(it.updatedAt))); sync.itemChanged(id) }
    }

    /**
     * Fixes a wrong catalog match: points the item at [entry] and replaces the facts that were copied from the
     * old match (name, series, year, season, designer, motif source). Null removes the link and keeps the facts.
     */
    suspend fun relink(id: String, entry: CatalogEntry?) {
        val raw = dao.getRaw(id) ?: return
        val ownEntry = "u-$id"
        val base = if (raw.inCatalog && entry?.id != ownEntry) raw.copy(inCatalog = false) else raw
        val updated = if (entry == null) base.copy(catalogId = null) else base.copy(
            catalogId = entry.id, name = entry.name, series = entry.series, year = entry.year,
            season = entry.season, designer = entry.designer, motifSource = entry.motifSource,
        )
        dao.upsert(updated.copy(updatedAt = nextStamp(updated.updatedAt)))
        sync.itemChanged(id)
    }

    /**
     * After a catalog update: items without a catalog link whose name is exactly a catalog name (English, Finnish or
     * another known name) of the same type get linked, so they show the picture and facts. Only the link is set;
     * the name the user typed is kept. Returns how many were linked.
     */
    suspend fun linkToCatalog(): Int {
        var linked = 0
        dao.getAll().filter { it.deletedAt == null && it.catalogId == null && it.category != Category.Sett }.forEach { raw ->
            // Typed wishes were always stored as mugs, so for a wish any type counts (and the type follows the entry).
            val entry = (if (raw.status == Status.Onske) catalog.matchByName(raw.name) else catalog.matchByName(raw.name, raw.category))
                ?.takeIf { !it.custom } ?: return@forEach
            dao.upsert(raw.copy(catalogId = entry.id, category = entry.category, updatedAt = nextStamp(raw.updatedAt)))
            sync.itemChanged(raw.id)
            linked++
        }
        return linked
    }

    /** Items the user added to the catalog, as catalog entries are built from them. */
    fun catalogSources(): Flow<List<CollectionItem>> = dao.observeCatalogSources()

    /** "Add to catalog": the item becomes catalog entry "u-<id>" (so later scans of the same thing can match it) and links to it. */
    suspend fun addToCatalog(id: String) {
        val raw = dao.getRaw(id) ?: return
        dao.upsert(raw.copy(inCatalog = true, catalogId = "u-$id", updatedAt = nextStamp(raw.updatedAt)))
        sync.itemChanged(id)
    }

    suspend fun removeFromCatalog(id: String) {
        val raw = dao.getRaw(id) ?: return
        dao.upsert(raw.copy(inCatalog = false, catalogId = raw.catalogId?.takeIf { it != "u-$id" }, updatedAt = nextStamp(raw.updatedAt)))
        sync.itemChanged(id)
    }

    /** Result of "Recognize again": a new type and/or a new catalog match (null entry = no match fits, the link is removed). */
    suspend fun applyRecognition(id: String, entry: CatalogEntry?, type: Category?) {
        if (type != null) setCategory(id, type)
        relink(id, entry)
    }

    /** A scan saw the original sticker, hang tag or unopened packaging: switch them on. What was not seen is left as it is. */
    suspend fun markTagsSeen(id: String, sticker: Boolean, hangTag: Boolean, sealed: Boolean = false, parts: List<SetPart> = emptyList()) {
        if (!sticker && !hangTag && !sealed && parts.isEmpty()) return
        val raw = dao.getRaw(id) ?: return
        val updated = raw.copy(
            originalSticker = raw.originalSticker || sticker, hangTag = raw.hangTag || hangTag, sealed = raw.sealed || sealed,
            // a set's contents are filled in once; what the user already listed is kept
            setContents = raw.setContents ?: SetParts.encode(parts),
        )
        if (updated == raw) return
        dao.upsert(updated.copy(updatedAt = nextStamp(updated.updatedAt)))
        sync.itemChanged(id)
    }

    /** "I have it now": moves a wishlist item to the collection. */
    suspend fun markOwned(id: String) {
        dao.get(id)?.let { dao.upsert(it.copy(status = Status.Samling, updatedAt = nextStamp(it.updatedAt))); sync.itemChanged(id) }
        onAddedToCollection(id)
    }

    /** File names of all photos any item (even soft-deleted) still refers to. */
    suspend fun referencedPhotos(): Set<String> =
        dao.getAll().flatMap { listOfNotNull(it.motifPhotoPath, it.motifBackPhotoPath, it.bottomPhotoPath) }.toSet()

    /** All dated price estimates for one item, oldest first. */
    fun pricePoints(itemId: String): Flow<List<PricePoint>> = priceDao.observeFor(itemId)

    /** Every price estimate, oldest first (for the collection total over time). */
    fun allPricePoints(): Flow<List<PricePoint>> = priceDao.observeAll()

    suspend fun removeEmptyPricePoints() = priceDao.deleteEmpty()

    /** Each lookup is kept as its own point so the price development builds up over time. */
    suspend fun addPricePoint(point: PricePoint) { priceDao.insert(point); sync.pointAdded(point) }

    suspend fun delete(id: String) {
        dao.softDelete(id, System.currentTimeMillis())
        sync.itemChanged(id)
    }

    /** Items in the collection (not the wishlist) that are this catalog mug; used to warn before adding a second. */
    suspend fun ownedCopies(catalogId: String, category: Category): List<CollectionItem> =
        dao.getByCatalog(catalogId, Status.Samling).filter { it.category == category } +
            // a set that holds it counts too (only when the catalog entry is that kind of thing)
            (if (catalog.find(catalogId)?.category == category)
                dao.getAll().filter { it.deletedAt == null && it.status == Status.Samling && catalogId in it.setCatalogIds(catalog) }
            else emptyList())

    /** Everything that was deleted, newest first, so a mistake can be undone. */
    fun deleted(): Flow<List<CollectionItem>> =
        dao.observeDeleted().map { list -> list.map { it.withCatalog(catalog) } }

    suspend fun restore(id: String) {
        dao.restore(id, System.currentTimeMillis())
        sync.itemChanged(id)
    }
}
