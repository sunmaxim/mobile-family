package ru.ite.family.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MemberEntity::class,
        CategoryEntity::class,
        EventEntity::class,
        EventParticipantEntity::class,
        TaskEntity::class,
        TaskAssigneeEntity::class,
        ShoppingCardEntity::class,
        ShoppingItemEntity::class,
        SyncStateEntity::class,
        SyncConflictEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class FamilyDatabase : RoomDatabase() {
    abstract fun memberDao(): MemberDao
    abstract fun categoryDao(): CategoryDao
    abstract fun eventDao(): EventDao
    abstract fun taskDao(): TaskDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun syncDao(): SyncDao

    companion object {
        @Volatile
        private var instance: FamilyDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `event_participants` " +
                        "(`eventId` TEXT NOT NULL, `memberId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`eventId`, `memberId`))",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("members", "categories", "events", "tasks", "shopping_cards", "shopping_items")
                    .forEach { table ->
                        db.execSQL(
                            "ALTER TABLE `$table` ADD COLUMN `revision` INTEGER NOT NULL DEFAULT 0",
                        )
                        db.execSQL(
                            "ALTER TABLE `$table` ADD COLUMN `pendingSync` INTEGER NOT NULL DEFAULT 0",
                        )
                    }
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_state` (`id` INTEGER NOT NULL, " +
                        "`serverUrl` TEXT NOT NULL, `deviceId` TEXT, `memberId` TEXT, " +
                        "`cursor` INTEGER NOT NULL, `lastSyncAt` INTEGER, `lastError` TEXT, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sync_conflicts` (`id` TEXT NOT NULL, " +
                        "`entity` TEXT NOT NULL, `entityId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`serverJson` TEXT NOT NULL, `localJson` TEXT NOT NULL, " +
                        "`serverRevision` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // События появились в синке после первого подключения к серверу:
                // один раз помечаем существующие, чтобы выгрузить их на сервер.
                db.execSQL("UPDATE events SET pendingSync = 1")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `events` ADD COLUMN `seriesId` TEXT")
                db.execSQL(
                    "ALTER TABLE `events` ADD COLUMN `repeatWeekdays` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE `events` ADD COLUMN `repeatMonthlyDay` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL("ALTER TABLE `events` ADD COLUMN `repeatUntilEpochDay` INTEGER")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `seriesId` TEXT")
                db.execSQL(
                    "ALTER TABLE `tasks` ADD COLUMN `repeatWeekdays` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE `tasks` ADD COLUMN `repeatMonthlyDay` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL("ALTER TABLE `tasks` ADD COLUMN `repeatUntilEpochDay` INTEGER")
            }
        }

        fun get(context: Context): FamilyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FamilyDatabase::class.java,
                    "family.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
    }
}
