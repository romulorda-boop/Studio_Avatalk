package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [ConversationEntity::class, MessageEntity::class, MemoryFactEntity::class],
  version = 1,
  exportSchema = false,
)
abstract class AuraDatabase : RoomDatabase() {
  abstract fun conversationDao(): ConversationDao
  abstract fun messageDao(): MessageDao
  abstract fun memoryDao(): MemoryDao

  companion object {
    @Volatile private var instance: AuraDatabase? = null

    fun getInstance(context: Context): AuraDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          AuraDatabase::class.java,
          "aura_3d_local.db",
        ).build().also { instance = it }
      }
    }
  }
}
