package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [VpnProfileEntity::class, SubscriptionEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AzadDatabase : RoomDatabase() {
    abstract fun azadDao(): AzadDao

    companion object {
        @Volatile
        private var INSTANCE: AzadDatabase? = null

        fun getInstance(context: Context): AzadDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AzadDatabase::class.java,
                    "azadnet_vault.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
