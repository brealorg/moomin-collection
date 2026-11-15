package no.mummi.samling.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [CollectionItem::class, PricePoint::class, BasePrice::class], version = 9, exportSchema = true)
abstract class MummiDatabase : RoomDatabase() {
    abstract fun collectionDao(): CollectionDao
    abstract fun pricePointDao(): PricePointDao
    abstract fun basePriceDao(): BasePriceDao

    companion object {
        /** v2: stamp reading from the bottom photo. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN stampInfo TEXT")
            }
        }

        /** v3: photo of the second side. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN motifBackPhotoPath TEXT")
            }
        }

        /** v4: dated market price estimates (price development over time). */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `price_points` (`id` TEXT NOT NULL, `itemId` TEXT NOT NULL, " +
                        "`checkedAt` INTEGER NOT NULL, `lowNok` INTEGER, `highNok` INTEGER, `basis` TEXT NOT NULL, " +
                        "`confidence` TEXT NOT NULL, `note` TEXT, `sourcesJson` TEXT NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_price_points_itemId` ON `price_points` (`itemId`)")
            }
        }

        /** v5: who added the item. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN addedBy TEXT")
            }
        }

        /** v6: items the user added to the catalog. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN inCatalog INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v7: original sticker and hang tag. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN originalSticker INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE items ADD COLUMN hangTag INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v8: unopened flag and the contents of a set. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE items ADD COLUMN sealed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE items ADD COLUMN setContents TEXT")
            }
        }

        /** v9: shared market price per catalog entry, adjusted per item. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `base_prices` (`catalogId` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`checkedAt` INTEGER NOT NULL, `lowNok` INTEGER, `highNok` INTEGER, `basis` TEXT NOT NULL, " +
                        "`confidence` TEXT NOT NULL, `note` TEXT, `sourcesJson` TEXT NOT NULL, PRIMARY KEY(`catalogId`, `category`))"
                )
            }
        }

        fun create(context: Context): MummiDatabase =
            Room.databaseBuilder(context, MummiDatabase::class.java, "mummi.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                .build()
    }
}
