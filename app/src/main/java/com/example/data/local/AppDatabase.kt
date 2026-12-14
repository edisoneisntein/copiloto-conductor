package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [OfferEntity::class, EventLogEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun offerDao(): OfferDao
    abstract fun eventLogDao(): EventLogDao

    companion object {
        private const val DATABASE_NAME = "copiloto_conductor_local.db"

        /**
         * Migración segura v1 -> v2 que conserva todas las ofertas y registros previos del conductor.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE offers ADD COLUMN pickupTimeMinutes INTEGER")
                db.execSQL("ALTER TABLE offers ADD COLUMN tripTimeMinutes INTEGER")
                db.execSQL("ALTER TABLE offers ADD COLUMN completeness TEXT NOT NULL DEFAULT 'PARCIAL'")
                db.execSQL("ALTER TABLE offers ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVA'")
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
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
