package com.beeregg2001.komorebi.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.dao.LastChannelDao
import com.beeregg2001.komorebi.data.local.dao.WatchHistoryDao
import com.beeregg2001.komorebi.data.local.dao.EpgCacheDao // ★復元
import com.beeregg2001.komorebi.data.local.dao.RecordedProgramDao
import com.beeregg2001.komorebi.data.local.dao.SyncMetaDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    val MIGRATION_15_16: Migration = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `watch_history_new` (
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
                    `profileId` TEXT NOT NULL DEFAULT 'default',
                    PRIMARY KEY(`profileId`, `id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `watch_history_new` (
                    `id`, `title`, `description`, `detailJson`, `startTime`, `endTime`,
                    `duration`, `videoId`, `playbackPosition`, `watchedAt`,
                    `tileColumns`, `tileRows`, `tileInterval`, `tileWidth`, `tileHeight`, `profileId`
                )
                SELECT
                    `id`, `title`, `description`, `detailJson`, `startTime`, `endTime`,
                    `duration`, `videoId`, `playbackPosition`, `watchedAt`,
                    `tileColumns`, `tileRows`, `tileInterval`, `tileWidth`, `tileHeight`, 'default'
                FROM `watch_history`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `watch_history`")
            db.execSQL("ALTER TABLE `watch_history_new` RENAME TO `watch_history`")

            db.execSQL(
                "ALTER TABLE `last_watched_channel` ADD COLUMN `profileId` TEXT NOT NULL DEFAULT 'default'"
            )
        }
    }

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, "komorebi.db")
            .addMigrations(MIGRATION_15_16)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideWatchHistoryDao(database: AppDatabase): WatchHistoryDao {
        return database.watchHistoryDao()
    }

    @Provides
    fun provideLastChannelDao(database: AppDatabase): LastChannelDao {
        return database.lastChannelDao()
    }

    // ★復元: EPGキャッシュ用のDaoのProvide
    @Provides
    fun provideEpgCacheDao(database: AppDatabase): EpgCacheDao {
        return database.epgCacheDao()
    }

    // 同期エンジン用のDaoのProvide
    @Provides
    fun provideRecordedProgramDao(database: AppDatabase): RecordedProgramDao {
        return database.recordedProgramDao()
    }

    @Provides
    fun provideSyncMetaDao(database: AppDatabase): SyncMetaDao {
        return database.syncMetaDao()
    }

}
