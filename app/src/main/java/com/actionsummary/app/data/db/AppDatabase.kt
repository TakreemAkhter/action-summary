package com.actionsummary.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatFilterEntity::class,
        RawMessageEntity::class,
        DigestRunEntity::class,
        DigestItemEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatFilterDao(): ChatFilterDao
    abstract fun rawMessageDao(): RawMessageDao
    abstract fun digestDao(): DigestDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_filters ADD COLUMN chatType TEXT NOT NULL DEFAULT 'chat'")
                db.execSQL("UPDATE chat_filters SET chatType = 'group' WHERE isGroup = 1")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "action_summary.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
