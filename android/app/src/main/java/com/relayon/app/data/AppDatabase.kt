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

@Database(
    entities = [AlertEntity::class, DeliveryEntity::class, GatewayJob::class, GatewayEvent::class],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun alerts(): AlertDao
    abstract fun gateway(): GatewayDao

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

        /** SMS gateway mode: messages from the server and reports waiting to go back. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS gateway_jobs (id TEXT NOT NULL PRIMARY KEY, toPhone TEXT NOT NULL, body TEXT NOT NULL, " +
                        "sendAt INTEGER NOT NULL, status TEXT NOT NULL, error TEXT, receivedAt INTEGER NOT NULL, sentAt INTEGER)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_gateway_jobs_status_sendAt ON gateway_jobs (status, sendAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_gateway_jobs_toPhone ON gateway_jobs (toPhone)")
                db.execSQL("CREATE TABLE IF NOT EXISTS gateway_outbox (eid TEXT NOT NULL PRIMARY KEY, json TEXT NOT NULL, createdAt INTEGER NOT NULL)")
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "relayon.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
                .also { instance = it }
        }
    }
}
