package com.musevault.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [PhotoEntity::class, PhotoTagEntity::class, CollectionEntity::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun photoDao(): PhotoDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `collections` (
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`name`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `collections` (`name`, `createdAt`)
                    SELECT DISTINCT `collection`, MIN(`createdAt`)
                    FROM `photos`
                    WHERE `collection` != '' AND `collection` != '默认画廊'
                    GROUP BY `collection`
                    """.trimIndent()
                )
                db.execSQL("UPDATE `photos` SET `collection` = '' WHERE `collection` = '默认画廊'")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_collection` ON `photos` (`collection`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_colorFamily` ON `photos` (`colorFamily`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_createdAt` ON `photos` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_liked` ON `photos` (`liked`)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `contentHash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `dHash` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_contentHash` ON `photos` (`contentHash`)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "musevault.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
