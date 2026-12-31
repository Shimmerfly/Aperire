package com.dollchestra.aperire.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import com.dollchestra.aperire.domain.extension.WorkSerialStatus

internal class AppDatabaseConverters {
    @TypeConverter
    fun fromWorkSerialStatus(value: WorkSerialStatus): String = value.name

    @TypeConverter
    fun toWorkSerialStatus(raw: String): WorkSerialStatus =
        runCatching { WorkSerialStatus.valueOf(raw) }.getOrDefault(WorkSerialStatus.Unknown)

    @TypeConverter
    fun fromNativeFootnotePatchOp(value: NativeFootnotePatchOp): String = value.name

    @TypeConverter
    fun toNativeFootnotePatchOp(raw: String): NativeFootnotePatchOp =
        runCatching { NativeFootnotePatchOp.valueOf(raw) }.getOrDefault(NativeFootnotePatchOp.OVERRIDE)
}

@Database(
    entities = [
        BookEntity::class,
        BookSourceEntity::class,
        BookFingerprintEntity::class,
        BookTombstoneEntity::class,
        BookManifestEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        ReadingHistoryEntity::class,
        CategoryEntity::class,
        BookCategoryCrossRef::class,
        BookshelfStateEntity::class,
        BookmarkEntity::class,
        NativeFootnotePatchEntity::class,
        RemoteBookBindingEntity::class,
        RemoteChapterCacheEntity::class
    ],
    version = 10,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 8, to = 9),
    ],
    exportSchema = true
)
@TypeConverters(AppDatabaseConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao
    abstract fun categoryDao(): CategoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun nativeFootnotePatchDao(): NativeFootnotePatchDao
    abstract fun readingHistoryDao(): ReadingHistoryDao
    abstract fun remoteBookDao(): RemoteBookDao

    companion object {
        private const val DATABASE_NAME = "aperire.db"
        private const val SQLITE_CACHE_SIZE_KIB = 8192
        private const val SQLITE_BUSY_TIMEOUT_MS = 5000

        val MIGRATION_3_4: Migration = DatabaseMigrations.MIGRATION_3_4
        val MIGRATION_4_5: Migration = DatabaseMigrations.MIGRATION_4_5
        val MIGRATION_5_6: Migration = DatabaseMigrations.MIGRATION_5_6
        val MIGRATION_7_8: Migration = DatabaseMigrations.MIGRATION_7_8
        val MIGRATION_9_10: Migration = DatabaseMigrations.MIGRATION_9_10
        val ALL_MIGRATIONS: Array<Migration> = DatabaseMigrations.ALL

        private val SQLITE_OPTIMIZATION_CALLBACK = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                configureSqliteConnection(db)
            }
        }

        internal fun configureSqliteConnection(db: SupportSQLiteDatabase) {
            // 部分 PRAGMA（如 busy_timeout）在 Android SQLite 上会返回单行结果，统一走 query().use 避免 execSQL 抛异常
            val pragmas = arrayOf(
                "PRAGMA synchronous = NORMAL",
                "PRAGMA temp_store = MEMORY",
                "PRAGMA cache_size = -$SQLITE_CACHE_SIZE_KIB",
                "PRAGMA busy_timeout = $SQLITE_BUSY_TIMEOUT_MS",
                "PRAGMA optimize",
            )
            for (sql in pragmas) {
                db.query(sql).use { it.moveToFirst() }
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(*ALL_MIGRATIONS)
                    .addCallback(SQLITE_OPTIMIZATION_CALLBACK)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
