package no.mummi.samling.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Stored by name, so new kinds can go anywhere in the list (Annet stays last in the UI). */
enum class Category { Kopp, MiniKopp, Bolle, Tallerken, Kanne, Sett, Annet }
enum class Season { Sommer, Vinter }
enum class Condition { SomNy, MegetGod, God, Slitt }
enum class Status { Samling, Onske }

/**
 * One thing in the user's collection or wishlist.
 *
 * Sync-ready by design: UUID primary key (no autoincrement clashes between devices),
 * [updatedAt] for last-write-wins merging, and soft delete via [deletedAt] so a delete
 * can be propagated. Photo paths are relative to the app's files dir.
 */
@Entity(tableName = "items", indices = [Index("status"), Index("deletedAt")])
data class CollectionItem(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    /** Null for things the user added that are not in the catalog. */
    val catalogId: String? = null,
    val name: String,
    val category: Category = Category.Kopp,
    val series: String? = null,
    val year: Int? = null,
    val season: Season? = null,
    val designer: String? = null,
    val motifSource: String? = null,
    val status: Status = Status.Samling,
    val condition: Condition? = null,
    val originalBox: Boolean = false,
    /** The shop sticker (barcode label with product name) is still on it; raises the value for collectors. */
    @androidx.room.ColumnInfo(defaultValue = "0") val originalSticker: Boolean = false,
    /** The "by Arabia" card hanging from the handle is still there. */
    @androidx.room.ColumnInfo(defaultValue = "0") val hangTag: Boolean = false,
    /** Never taken out of the original packaging (a sealed set or a boxed item that was never opened). */
    @androidx.room.ColumnInfo(defaultValue = "0") val sealed: Boolean = false,
    /** For a set: JSON list of the things in it (see SetParts). */
    val setContents: String? = null,
    val purchasePriceNok: Int? = null,
    val ownValueNok: Int? = null,
    val note: String? = null,
    val motifPhotoPath: String? = null,
    val bottomPhotoPath: String? = null,
    /** Second side of the mug: many mugs have a different motif on each side. */
    val motifBackPhotoPath: String? = null,
    /** JSON of an ai.StampReading from the bottom photo, or null. */
    val stampInfo: String? = null,
    /** Name of the person who added it (from Settings on the phone that created it); null for older items. */
    val addedBy: String? = null,
    /** The user put this item into the catalog (for things the built-in catalog lacks): it then has the catalog id "u-<id>". */
    @androidx.room.ColumnInfo(defaultValue = "0") val inCatalog: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
)
