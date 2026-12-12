package ru.ite.family.data.local

import android.database.Cursor
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Проверка рукописных миграций Room (версии 1…12).
 *
 * Схемы версий ниже 11 никогда не экспортировались (`exportSchema` был выключен),
 * поэтому `MigrationTestHelper.createDatabase(name, 1)` недоступен: старых JSON нет.
 * Вместо этого стартовая база нужной версии создаётся «снимком» SQL — таблицы в том
 * виде, в каком их давала схема на этой версии (выведено из самих миграций).
 * Конечные схемы (11, 12) проверяются настоящими `11.json`/`12.json`, которые KSP
 * генерирует в `app/schemas` при сборке.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private companion object {
        const val TEST_DB = "migration-test.db"
    }

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FamilyDatabase::class.java,
    )

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var rawHelper: SupportSQLiteOpenHelper? = null

    @After
    fun tearDown() {
        rawHelper?.close()
        rawHelper = null
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun migrate9To10_createsDocumentTables() {
        val db = createRawDatabase(version = 9, tables = TABLES_V9_SQL)
        db.insertMember(id = "m1", name = "Мама")
        db.execSQL("INSERT INTO `event_ticket_holders` (`eventId`, `memberId`) VALUES ('e1', 'm1')")
        db.close()

        // Открываем уже как версию 10 (onUpgrade — no-op) и применяем только 9→10.
        val db10 = openAtVersion(10)
        FamilyDatabase.MIGRATION_9_10.migrate(db10)

        DOCUMENT_TABLE_NAMES.forEach {
            assertTrue("нет таблицы $it после 9→10", db10.tableExists(it))
        }
        assertTrue("9→10 не должна удалять event_ticket_holders", db10.tableExists("event_ticket_holders"))
        assertEquals(1L, db10.count("members"))
        assertEquals(1L, db10.count("event_ticket_holders"))
        db10.close()
    }

    @Test
    fun migrate10To11_dropsTicketHoldersAndKeepsRows() {
        val db = createRawDatabase(version = 10, tables = TABLES_V10_SQL)
        db.insertMember(id = "m1", name = "Мама")
        db.execSQL("INSERT INTO `event_ticket_holders` (`eventId`, `memberId`) VALUES ('e1', 'm1')")
        db.close()

        // Конечная схема сверяется с сгенерированным 11.json.
        val db11 = helper.runMigrationsAndValidate(
            TEST_DB,
            11,
            true,
            *FamilyDatabase.ALL_MIGRATIONS,
        )

        assertFalse("таблица event_ticket_holders должна быть удалена", db11.tableExists("event_ticket_holders"))
        assertTrue(db11.tableExists("event_participants"))
        assertTrue(db11.tableExists("documents"))
        assertEquals(1L, db11.count("members"))
        assertEquals("Мама", db11.stringValue("SELECT `name` FROM `members` WHERE `id` = 'm1'"))
        db11.close()
    }

    @Test
    fun migrate1To11_keepsRows() {
        val db = createRawDatabase(version = 1, tables = TABLES_V1_SQL)
        db.execSQL(
            "INSERT INTO `members` (`id`, `name`, `kind`, `color`, `avatar`, `createdAt`, " +
                "`updatedAt`, `deletedAt`) VALUES ('m1', 'Папа', 'adult', 0, NULL, 1, 1, NULL)",
        )
        db.execSQL(
            "INSERT INTO `events` (`id`, `categoryId`, `title`, `placeName`, `address`, " +
                "`startsAt`, `durationMin`, `allDay`, `note`, `status`, `createdAt`, " +
                "`updatedAt`, `deletedAt`) VALUES ('e1', 'c1', 'Футбол', '', '', 1000, 60, 0, '', " +
                "'planned', 1, 1, NULL)",
        )
        db.close()

        val db11 = helper.runMigrationsAndValidate(
            TEST_DB,
            11,
            true,
            *FamilyDatabase.ALL_MIGRATIONS,
        )

        assertEquals(1L, db11.count("members"))
        assertEquals("Папа", db11.stringValue("SELECT `name` FROM `members` WHERE `id` = 'm1'"))
        assertEquals(1L, db11.count("events"))
        assertEquals("Футбол", db11.stringValue("SELECT `title` FROM `events` WHERE `id` = 'e1'"))

        // Колонки, добавленные миграциями, встали со значениями по умолчанию.
        assertEquals(1L, db11.longValue("SELECT `reminderEnabled` FROM `events` WHERE `id` = 'e1'"))
        assertEquals(0L, db11.longValue("SELECT `revision` FROM `events` WHERE `id` = 'e1'"))
        assertEquals(0L, db11.longValue("SELECT `repeatWeekdays` FROM `events` WHERE `id` = 'e1'"))

        // Таблицы, появившиеся по пути 1→11, на месте; удалённая — удалена.
        listOf(
            "event_participants",
            "sync_state",
            "sync_conflicts",
            "event_attachments",
            "folders",
            "documents",
            "tags",
            "document_tags",
        ).forEach { assertTrue("нет таблицы $it после 1→11", db11.tableExists(it)) }
        assertFalse(db11.tableExists("event_ticket_holders"))
        db11.close()
    }

    /** Создаёт пустую БД нужной версии из снимка SQL и оставляет её открытой. */
    private fun createRawDatabase(version: Int, tables: List<String>): SupportSQLiteDatabase {
        context.deleteDatabase(TEST_DB)
        rawHelper = openHelper(version) { db -> tables.forEach { db.execSQL(it) } }
        return rawHelper!!.writableDatabase
    }

    /** Открывает существующую БД как другую версию без пересоздания таблиц. */
    private fun openAtVersion(version: Int): SupportSQLiteDatabase {
        rawHelper?.close()
        rawHelper = openHelper(version, createTables = {})
        return rawHelper!!.writableDatabase
    }

    private fun openHelper(
        version: Int,
        createTables: (SupportSQLiteDatabase) -> Unit,
    ): SupportSQLiteOpenHelper {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(TEST_DB)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) = createTables(db)
                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                },
            )
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(config)
    }

    @Test
    fun migrate11To12_addsReminderMinutesWithoutLosingRows() {
        val db = createRawDatabase(version = 11, tables = TABLES_V10_SQL)
        db.insertMember(id = "m1", name = "Мама")
        db.execSQL(
            "INSERT INTO `events` (`id`, `categoryId`, `title`, `startsAt`) " +
                "VALUES ('e1', NULL, 'Событие', 0)",
        )
        db.close()

        val db12 = helper.runMigrationsAndValidate(TEST_DB, 12, true, *FamilyDatabase.ALL_MIGRATIONS)
        assertEquals(1L, db12.count("events"))
        db12.query("SELECT `reminderMinutesBefore` FROM `events` WHERE `id` = 'e1'").use { cursor ->
            assertTrue("строка события должна остаться", cursor.moveToFirst())
            assertTrue("новое поле по умолчанию NULL", cursor.isNull(0))
        }
        db12.close()
    }

}

private fun SupportSQLiteDatabase.insertMember(id: String, name: String) {
    execSQL(
        "INSERT INTO `members` (`id`, `name`, `kind`, `color`, `avatar`, `revision`, " +
            "`pendingSync`, `createdAt`, `updatedAt`, `deletedAt`) " +
            "VALUES ('$id', '$name', 'adult', 0, NULL, 0, 0, 1, 1, NULL)",
    )
}

private fun SupportSQLiteDatabase.tableExists(table: String): Boolean =
    query(
        "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?",
        arrayOf(table),
    ).use { it.moveToFirst() && it.getInt(0) > 0 }

private fun SupportSQLiteDatabase.count(table: String): Long =
    query("SELECT COUNT(*) FROM `$table`").use { cursor: Cursor ->
        cursor.moveToFirst()
        cursor.getLong(0)
    }

private fun SupportSQLiteDatabase.longValue(sql: String): Long =
    query(sql).use { cursor: Cursor ->
        cursor.moveToFirst()
        cursor.getLong(0)
    }

private fun SupportSQLiteDatabase.stringValue(sql: String): String? =
    query(sql).use { cursor: Cursor ->
        cursor.moveToFirst()
        cursor.getString(0)
    }

private val DOCUMENT_TABLE_NAMES = setOf("folders", "documents", "tags", "document_tags")

/** Таблица «Билеты у»: жила в версиях 9 и 10, удалена миграцией 10→11. */
private val TICKET_HOLDERS_SQL = listOf(
    "CREATE TABLE IF NOT EXISTS `event_ticket_holders` (" +
        "`eventId` TEXT NOT NULL, `memberId` TEXT NOT NULL, " +
        "PRIMARY KEY(`eventId`, `memberId`))",
)

/** Схема версии 11 (совпадает с app/schemas/…/11.json), но с именами таблиц. */
private val TABLES_V11_SQL: Map<String, List<String>> = mapOf(
    "members" to listOf(
        "CREATE TABLE IF NOT EXISTS `members` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
            "`kind` TEXT NOT NULL, `color` INTEGER NOT NULL, `avatar` TEXT, " +
            "`revision` INTEGER NOT NULL, `pendingSync` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
            "PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_members_kind` ON `members` (`kind`)",
    ),
    "categories" to listOf(
        "CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
            "`emoji` TEXT NOT NULL, `color` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
            "`revision` INTEGER NOT NULL, `pendingSync` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
            "PRIMARY KEY(`id`))",
    ),
    "events" to listOf(
        "CREATE TABLE IF NOT EXISTS `events` (`id` TEXT NOT NULL, `categoryId` TEXT NOT NULL, " +
            "`title` TEXT NOT NULL, `placeName` TEXT NOT NULL, `address` TEXT NOT NULL, " +
            "`startsAt` INTEGER NOT NULL, `durationMin` INTEGER NOT NULL, `allDay` INTEGER NOT NULL, " +
            "`note` TEXT NOT NULL, `status` TEXT NOT NULL, `seriesId` TEXT, " +
            "`repeatWeekdays` INTEGER NOT NULL, `repeatMonthlyDay` INTEGER NOT NULL, " +
            "`repeatUntilEpochDay` INTEGER, `reminderEnabled` INTEGER NOT NULL, " +
            "`revision` INTEGER NOT NULL, `pendingSync` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
            "PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_events_startsAt` ON `events` (`startsAt`)",
        "CREATE INDEX IF NOT EXISTS `index_events_categoryId` ON `events` (`categoryId`)",
    ),
    "event_attachments" to listOf(
        "CREATE TABLE IF NOT EXISTS `event_attachments` (`id` TEXT NOT NULL, " +
            "`eventId` TEXT NOT NULL, `filename` TEXT NOT NULL, `contentType` TEXT NOT NULL, " +
            "`size` INTEGER NOT NULL, `localPath` TEXT, `pendingUpload` INTEGER NOT NULL, " +
            "`revision` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
            "PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_event_attachments_eventId` " +
            "ON `event_attachments` (`eventId`)",
    ),
    "event_participants" to listOf(
        "CREATE TABLE IF NOT EXISTS `event_participants` (`eventId` TEXT NOT NULL, " +
            "`memberId` TEXT NOT NULL, PRIMARY KEY(`eventId`, `memberId`))",
    ),
    "folders" to listOf(
        "CREATE TABLE IF NOT EXISTS `folders` (`id` TEXT NOT NULL, `parentId` TEXT, " +
            "`name` TEXT NOT NULL, `depth` INTEGER NOT NULL, `revision` INTEGER NOT NULL, " +
            "`pendingSync` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_folders_parentId` ON `folders` (`parentId`)",
    ),
    "documents" to listOf(
        "CREATE TABLE IF NOT EXISTS `documents` (`id` TEXT NOT NULL, `folderId` TEXT, " +
            "`name` TEXT NOT NULL, `mime` TEXT NOT NULL, `size` INTEGER NOT NULL, " +
            "`sha256` TEXT NOT NULL, `localPath` TEXT, `pendingUpload` INTEGER NOT NULL, " +
            "`revision` INTEGER NOT NULL, `pendingSync` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
            "PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_documents_folderId` ON `documents` (`folderId`)",
        "CREATE INDEX IF NOT EXISTS `index_documents_name` ON `documents` (`name`)",
    ),
    "tags" to listOf(
        "CREATE TABLE IF NOT EXISTS `tags` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
            "`revision` INTEGER NOT NULL, `pendingSync` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
            "PRIMARY KEY(`id`))",
    ),
    "document_tags" to listOf(
        "CREATE TABLE IF NOT EXISTS `document_tags` (`documentId` TEXT NOT NULL, " +
            "`tagId` TEXT NOT NULL, PRIMARY KEY(`documentId`, `tagId`))",
    ),
    "tasks" to listOf(
        "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
            "`description` TEXT NOT NULL, `dueDateEpochDay` INTEGER, `dueTimeMinutes` INTEGER, " +
            "`priority` TEXT NOT NULL, `status` TEXT NOT NULL, `seriesId` TEXT, " +
            "`repeatWeekdays` INTEGER NOT NULL, `repeatMonthlyDay` INTEGER NOT NULL, " +
            "`repeatUntilEpochDay` INTEGER, `revision` INTEGER NOT NULL, " +
            "`pendingSync` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_tasks_dueDateEpochDay` ON `tasks` (`dueDateEpochDay`)",
    ),
    "task_assignees" to listOf(
        "CREATE TABLE IF NOT EXISTS `task_assignees` (`taskId` TEXT NOT NULL, " +
            "`memberId` TEXT NOT NULL, PRIMARY KEY(`taskId`, `memberId`))",
    ),
    "shopping_cards" to listOf(
        "CREATE TABLE IF NOT EXISTS `shopping_cards` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
            "`status` TEXT NOT NULL, `archivedAt` INTEGER, `revision` INTEGER NOT NULL, " +
            "`pendingSync` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_shopping_cards_status` ON `shopping_cards` (`status`)",
    ),
    "shopping_items" to listOf(
        "CREATE TABLE IF NOT EXISTS `shopping_items` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
            "`title` TEXT NOT NULL, `checked` INTEGER NOT NULL, `checkedAt` INTEGER, " +
            "`position` INTEGER NOT NULL, `revision` INTEGER NOT NULL, " +
            "`pendingSync` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `index_shopping_items_cardId` ON `shopping_items` (`cardId`)",
    ),
    "sync_state" to listOf(
        "CREATE TABLE IF NOT EXISTS `sync_state` (`id` INTEGER NOT NULL, " +
            "`serverUrl` TEXT NOT NULL, `deviceId` TEXT, `memberId` TEXT, " +
            "`cursor` INTEGER NOT NULL, `lastSyncAt` INTEGER, `lastError` TEXT, " +
            "PRIMARY KEY(`id`))",
    ),
    "sync_conflicts" to listOf(
        "CREATE TABLE IF NOT EXISTS `sync_conflicts` (`id` TEXT NOT NULL, `entity` TEXT NOT NULL, " +
            "`entityId` TEXT NOT NULL, `title` TEXT NOT NULL, `serverJson` TEXT NOT NULL, " +
            "`localJson` TEXT NOT NULL, `serverRevision` INTEGER NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    ),
)

private val TABLES_V10_SQL: List<String> = TABLES_V11_SQL.values.flatten() + TICKET_HOLDERS_SQL

private val TABLES_V9_SQL: List<String> =
    TABLES_V11_SQL.filterKeys { it !in DOCUMENT_TABLE_NAMES }.values.flatten() + TICKET_HOLDERS_SQL

/** Схема версии 1: только таблицы первого MVP, без колонок, добавленных миграциями. */
private val TABLES_V1_SQL: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `members` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
        "`kind` TEXT NOT NULL, `color` INTEGER NOT NULL, `avatar` TEXT, " +
        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
        "PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_members_kind` ON `members` (`kind`)",
    "CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
        "`emoji` TEXT NOT NULL, `color` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
        "PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `events` (`id` TEXT NOT NULL, `categoryId` TEXT NOT NULL, " +
        "`title` TEXT NOT NULL, `placeName` TEXT NOT NULL, `address` TEXT NOT NULL, " +
        "`startsAt` INTEGER NOT NULL, `durationMin` INTEGER NOT NULL, `allDay` INTEGER NOT NULL, " +
        "`note` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
        "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_events_startsAt` ON `events` (`startsAt`)",
    "CREATE INDEX IF NOT EXISTS `index_events_categoryId` ON `events` (`categoryId`)",
    "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
        "`description` TEXT NOT NULL, `dueDateEpochDay` INTEGER, `dueTimeMinutes` INTEGER, " +
        "`priority` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
        "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
    "CREATE INDEX IF NOT EXISTS `index_tasks_dueDateEpochDay` ON `tasks` (`dueDateEpochDay`)",
    "CREATE TABLE IF NOT EXISTS `task_assignees` (`taskId` TEXT NOT NULL, " +
        "`memberId` TEXT NOT NULL, PRIMARY KEY(`taskId`, `memberId`))",
    "CREATE TABLE IF NOT EXISTS `shopping_cards` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
        "`status` TEXT NOT NULL, `archivedAt` INTEGER, `createdAt` INTEGER NOT NULL, " +
        "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_shopping_cards_status` ON `shopping_cards` (`status`)",
    "CREATE TABLE IF NOT EXISTS `shopping_items` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, " +
        "`title` TEXT NOT NULL, `checked` INTEGER NOT NULL, `checkedAt` INTEGER, " +
        "`position` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
        "`deletedAt` INTEGER, PRIMARY KEY(`id`))",
    "CREATE INDEX IF NOT EXISTS `index_shopping_items_cardId` ON `shopping_items` (`cardId`)",
)
