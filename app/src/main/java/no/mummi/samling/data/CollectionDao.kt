package no.mummi.samling.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {
    @Query("SELECT * FROM items WHERE deletedAt IS NULL AND status = :status ORDER BY name COLLATE NOCASE")
    fun observeByStatus(status: Status): Flow<List<CollectionItem>>

    @Query("SELECT * FROM items WHERE id = :id AND deletedAt IS NULL")
    fun observe(id: String): Flow<CollectionItem?>

    @Query("SELECT * FROM items WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): CollectionItem?

    /** Every row, including soft-deleted ones (their photos must be kept for sync). */
    @Query("SELECT * FROM items")
    suspend fun getAll(): List<CollectionItem>

    @Query("SELECT * FROM items WHERE catalogId = :catalogId AND status = :status AND deletedAt IS NULL")
    suspend fun getByCatalog(catalogId: String, status: Status): List<CollectionItem>

    /** Like [get] but also returns soft-deleted rows (needed when merging a backup). */
    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun getRaw(id: String): CollectionItem?

    /** Items the user added to the catalog; they act as catalog entries ("u-<id>"). */
    @Query("SELECT * FROM items WHERE inCatalog = 1 AND deletedAt IS NULL")
    fun observeCatalogSources(): Flow<List<CollectionItem>>

    @Upsert
    suspend fun upsert(item: CollectionItem)

    @Query("UPDATE items SET deletedAt = :now, updatedAt = MAX(:now, updatedAt + 1) WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    /** Deleted items, newest first: the "recently deleted" list. */
    @Query("SELECT * FROM items WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeDeleted(): Flow<List<CollectionItem>>

    /** Brings a soft-deleted item back; the new updatedAt makes the restore win when it syncs. */
    @Query("UPDATE items SET deletedAt = NULL, updatedAt = MAX(:now, updatedAt + 1) WHERE id = :id")
    suspend fun restore(id: String, now: Long)
}
