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
        EventAttachmentEntity::class,
        EventParticipantEntity::class,
        FolderEntity::class,
        DocumentEntity::class,
        TagEntity::class,
        DocumentTagEntity::class,
        TaskEntity::class,
        TaskAssigneeEntity::class,
        ShoppingCardEntity::class,
        ShoppingItemEntity::class,
        SyncStateEntity::class,
        SyncConflictEntity::class,
    ],
    version = 12,
    exportSchema = true,
)
abstract class FamilyDatabase : RoomDatabase() {
    abstract fun memberDao(): MemberDao
    abstract fun categoryDao(): CategoryDao
    abstract fun eventDao(): EventDao
    abstract fun eventAttachmentDao(): EventAttachmentDao
    abstract fun documentDao(): DocumentDao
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

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `events` ADD COLUMN `reminderEnabled` INTEGER NOT NULL DEFAULT 1",
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `event_attachments` (" +
                        "`id` TEXT NOT NULL, `eventId` TEXT NOT NULL, `filename` TEXT NOT NULL, " +
                        "`contentType` TEXT NOT NULL, `size` INTEGER NOT NULL, `localPath` TEXT, " +
                        "`pendingUpload` INTEGER NOT NULL DEFAULT 0, `revision` INTEGER NOT NULL DEFAULT 0, " +
                        "`createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_event_attachments_eventId` " +
                        "ON `event_attachments` (`eventId`)",
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `event_ticket_holders` " +
                        "(`eventId` TEXT NOT NULL, `memberId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`eventId`, `memberId`))",
                )
            }
        }

        /** Параметризуемый срок напоминания (null — прежние 24 ч / 09:00). */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `events` ADD COLUMN `reminderMinutesBefore` INTEGER")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `folders` (`id` TEXT NOT NULL, " +
                        "`parentId` TEXT, `name` TEXT NOT NULL, `depth` INTEGER NOT NULL, " +
                        "`revision` INTEGER NOT NULL DEFAULT 0, " +
                        "`pendingSync` INTEGER NOT NULL DEFAULT 0, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_folders_parentId` ON `folders` (`parentId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `documents` (`id` TEXT NOT NULL, " +
                        "`folderId` TEXT, `name` TEXT NOT NULL, `mime` TEXT NOT NULL, " +
                        "`size` INTEGER NOT NULL, `sha256` TEXT NOT NULL DEFAULT '', " +
                        "`localPath` TEXT, `pendingUpload` INTEGER NOT NULL DEFAULT 0, " +
                        "`revision` INTEGER NOT NULL DEFAULT 0, " +
                        "`pendingSync` INTEGER NOT NULL DEFAULT 0, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_folderId` ON `documents` (`folderId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_name` ON `documents` (`name`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tags` (`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `revision` INTEGER NOT NULL DEFAULT 0, " +
                        "`pendingSync` INTEGER NOT NULL DEFAULT 0, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `document_tags` (" +
                        "`documentId` TEXT NOT NULL, `tagId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`documentId`, `tagId`))",
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Функция «Билеты у» удалена (ненужный функционал).
                db.execSQL("DROP TABLE IF EXISTS `event_ticket_holders`")
            }
        }

        /** Все миграции по порядку: одно место правды для приложения и тестов. */
        internal val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
        )

        fun get(context: Context): FamilyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FamilyDatabase::class.java,
                    "family.db",
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
    }
}
