package com.beeregg2001.komorebi.data.local

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import com.beeregg2001.komorebi.data.local.entity.WatchHistoryEntity
import com.beeregg2001.komorebi.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppDatabaseMigrationTest {

    private lateinit var dbFile: File
    private var roomDb: AppDatabase? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        dbFile = context.getDatabasePath("migration_test_15_16.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
    }

    @After
    fun tearDown() {
        roomDb?.close()
        if (dbFile.exists()) dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
    }

    private fun createV15DatabaseWithSeedData() {
        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.use { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `watch_history` (
                    `id` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `detailJson` TEXT,
                    `startTime` TEXT NOT NULL,
                    `endTime` TEXT NOT NULL,
                    `duration` REAL NOT NULL,
                    `videoId` INTEGER NOT NULL,
                    `playbackPosition` REAL NOT NULL,
                    `watchedAt` INTEGER NOT NULL,
                    `tileColumns` INTEGER NOT NULL,
                    `tileRows` INTEGER NOT NULL,
                    `tileInterval` REAL NOT NULL,
                    `tileWidth` INTEGER NOT NULL,
                    `tileHeight` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `last_watched_channel` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `channelId` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `channelNumber` TEXT,
                    `networkId` INTEGER NOT NULL,
                    `serviceId` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `epg_cache` (
                    `channelType` TEXT NOT NULL,
                    `dataJson` TEXT NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`channelType`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `recorded_programs` (
                    `id` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `series_name` TEXT NOT NULL,
                    `is_episodic` INTEGER NOT NULL,
                    `start_time` TEXT NOT NULL,
                    `end_time` TEXT NOT NULL,
                    `video_duration` REAL NOT NULL,
                    `has_key_frames` INTEGER NOT NULL,
                    `is_recording` INTEGER NOT NULL,
                    `playback_position` REAL NOT NULL,
                    `channel_id` TEXT,
                    `channel_type` TEXT,
                    `channel_name` TEXT,
                    `genres` TEXT,
                    `tile_columns` INTEGER,
                    `tile_rows` INTEGER,
                    `tile_interval` REAL,
                    `tile_width` INTEGER,
                    `tile_height` INTEGER,
                    `direct_thumbnail_url` TEXT,
                    `api_thumbnail_url` TEXT,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_recorded_programs_channel_id_start_time` ON `recorded_programs` (`channel_id`, `start_time`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_recorded_programs_start_time` ON `recorded_programs` (`start_time`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_recorded_programs_title` ON `recorded_programs` (`title`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_recorded_programs_series_name` ON `recorded_programs` (`series_name`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `sync_meta` (
                    `id` INTEGER NOT NULL,
                    `last_synced_page` INTEGER NOT NULL,
                    `last_synced_at` INTEGER NOT NULL,
                    `is_initial_build_completed` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `epg_channel` (
                    `id` TEXT NOT NULL,
                    `displayChannelId` TEXT NOT NULL,
                    `networkId` INTEGER NOT NULL,
                    `serviceId` INTEGER NOT NULL,
                    `transportStreamId` INTEGER NOT NULL,
                    `remoconId` INTEGER NOT NULL,
                    `channelNumber` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `jikkyoForce` INTEGER,
                    `isSubchannel` INTEGER NOT NULL,
                    `isRadiochannel` INTEGER NOT NULL,
                    `isWatchable` INTEGER NOT NULL,
                    `hasPaidProgram` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `epg_program` (
                    `id` TEXT NOT NULL,
                    `channelId` TEXT NOT NULL,
                    `networkId` INTEGER NOT NULL,
                    `serviceId` INTEGER NOT NULL,
                    `eventId` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `extended` TEXT,
                    `detailJson` TEXT,
                    `startTime` TEXT NOT NULL,
                    `endTime` TEXT NOT NULL,
                    `startTimeEpoch` INTEGER NOT NULL,
                    `endTimeEpoch` INTEGER NOT NULL,
                    `duration` INTEGER NOT NULL,
                    `isFree` INTEGER NOT NULL,
                    `genresJson` TEXT,
                    `videoType` TEXT,
                    `audioType` TEXT,
                    `audioSamplingRate` TEXT,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`channelId`) REFERENCES `epg_channel`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_program_channelId` ON `epg_program` (`channelId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_program_startTimeEpoch` ON `epg_program` (`startTimeEpoch`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_program_endTimeEpoch` ON `epg_program` (`endTimeEpoch`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_epg_program_title` ON `epg_program` (`title`)")

            // Seed existing v15 watch_history and last_watched_channel rows
            db.execSQL(
                """
                INSERT INTO `watch_history` (
                    `id`, `title`, `description`, `detailJson`, `startTime`, `endTime`,
                    `duration`, `videoId`, `playbackPosition`, `watchedAt`,
                    `tileColumns`, `tileRows`, `tileInterval`, `tileWidth`, `tileHeight`
                ) VALUES (
                    42, 'Existing Show', 'Desc', '{"Cast":"Alice"}',
                    '2026-12-01T00:00:00+09:00', '2026-12-01T00:30:00+09:00',
                    1800.0, 42, 321.5, 1700000000000, 4, 4, 10.0, 320, 180
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `last_watched_channel` (
                    `id`, `channelId`, `name`, `type`, `channelNumber`, `networkId`, `serviceId`, `updatedAt`
                ) VALUES (
                    1, 'gr011', 'NHK総合', 'GR', '011', 32736, 1024, 1700000000000
                )
                """.trimIndent(),
            )
            db.version = 15
        }
    }

    @Test
    fun migrate15To16PreservesExistingRowsUnderDefaultAndSupportsCompositeKeys() = runBlocking {
        createV15DatabaseWithSeedData()

        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.name)
            .addMigrations(DatabaseModule.MIGRATION_15_16)
            .allowMainThreadQueries()
            .build()
        roomDb = db

        val watchHistoryDao = db.watchHistoryDao()
        val lastChannelDao = db.lastChannelDao()

        // 1. Existing v15 watch_history row is preserved under 'default'
        val migratedHistory = watchHistoryDao.getById(42, AppDatabase.DEFAULT_PROFILE_ID)
        assertNotNull(migratedHistory)
        assertEquals("Existing Show", migratedHistory!!.title)
        assertEquals(321.5, migratedHistory.playbackPosition, 0.01)
        assertEquals(AppDatabase.DEFAULT_PROFILE_ID, migratedHistory.profileId)

        // 2. Composite PK (profileId, id) allows another profile to save independent progress for id=42
        val childHistory = migratedHistory.copy(
            profileId = "child",
            playbackPosition = 999.0,
            watchedAt = 1800000000000L,
        )
        watchHistoryDao.insertOrUpdate(childHistory)

        assertEquals(321.5, watchHistoryDao.getById(42, "default")!!.playbackPosition, 0.01)
        assertEquals(999.0, watchHistoryDao.getById(42, "child")!!.playbackPosition, 0.01)
        assertNull(watchHistoryDao.getById(42, "guest"))

        // Clearing 'child' does not touch 'default'
        watchHistoryDao.clearForProfile("child")
        assertTrue(watchHistoryDao.getAllHistoryOnce("child").isEmpty())
        assertEquals(1, watchHistoryDao.getAllHistoryOnce("default").size)

        // 3. Existing v15 last_watched_channel row is preserved under 'default'
        val defaultChannels = lastChannelDao.getLastChannels("default").first()
        assertEquals(1, defaultChannels.size)
        assertEquals("gr011", defaultChannels.first().channelId)
        assertEquals("default", defaultChannels.first().profileId)

        // 4. LastChannelDao.insertOrUpdate scopes deduplication by profileId
        lastChannelDao.insertOrUpdate(
            LastChannelEntity(
                channelId = "gr011",
                name = "NHK総合 (Child)",
                type = "GR",
                channelNumber = "011",
                networkId = 32736L,
                serviceId = 1024L,
                updatedAt = 1800000000000L,
                profileId = "child",
            ),
        )
        assertEquals(1, lastChannelDao.getLastChannels("default").first().size)
        assertEquals("NHK総合", lastChannelDao.getLastChannels("default").first().first().name)
        assertEquals(1, lastChannelDao.getLastChannels("child").first().size)
        assertEquals("NHK総合 (Child)", lastChannelDao.getLastChannels("child").first().first().name)

        // Clearing 'child' channels leaves 'default' intact
        lastChannelDao.clearForProfile("child")
        assertTrue(lastChannelDao.getLastChannels("child").first().isEmpty())
        assertEquals(1, lastChannelDao.getLastChannels("default").first().size)
    }
}
