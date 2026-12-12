package com.relayon.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Converters {
    @TypeConverter fun kind(v: AlertKind): String = v.name
    @TypeConverter fun kind(v: String): AlertKind = AlertKind.valueOf(v)
    @TypeConverter fun channel(v: Channel): String = v.name
    @TypeConverter fun channel(v: String): Channel = Channel.valueOf(v)
    @TypeConverter fun status(v: DeliveryStatus): String = v.name
    @TypeConverter fun status(v: String): DeliveryStatus = DeliveryStatus.valueOf(v)
}

@Database(entities = [AlertEntity::class, DeliveryEntity::class], version = 3, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun alerts(): AlertDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE deliveries ADD COLUMN useSummary INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alerts ADD COLUMN payerPhone TEXT")
                db.execSQL("ALTER TABLE alerts ADD COLUMN account TEXT")
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "relayon.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
                .also { instance = it }
        }
    }
}
