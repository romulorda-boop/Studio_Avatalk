package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
  @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
  fun getAllConversations(): Flow<List<ConversationEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertConversation(conversation: ConversationEntity): Long

  @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
  suspend fun updateTitleAndTimestamp(id: Long, title: String, updatedAt: Long)

  @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :id")
  suspend fun updateTimestamp(id: Long, updatedAt: Long)

  @Query("DELETE FROM conversations WHERE id = :id")
  suspend fun deleteConversation(id: Long)

  @Query("DELETE FROM conversations")
  suspend fun deleteAllConversations()
}

@Dao
interface MessageDao {
  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
  fun getMessagesForConversation(conversationId: Long): Flow<List<MessageEntity>>

  @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
  suspend fun getMessagesSnapshot(conversationId: Long): List<MessageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(message: MessageEntity): Long

  @Query("UPDATE messages SET content = :content, emotion = :emotion WHERE id = :id")
  suspend fun updateMessageContent(id: Long, content: String, emotion: String)

  @Query("DELETE FROM messages")
  suspend fun deleteAllMessages()
}

@Dao
interface MemoryDao {
  @Query("SELECT * FROM memory_facts ORDER BY createdAt DESC")
  fun getAllFacts(): Flow<List<MemoryFactEntity>>

  @Query("SELECT * FROM memory_facts ORDER BY createdAt DESC LIMIT :limit")
  suspend fun getRecentFacts(limit: Int = 20): List<MemoryFactEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFact(fact: MemoryFactEntity): Long

  @Query("DELETE FROM memory_facts WHERE id = :id")
  suspend fun deleteFact(id: Long)

  @Query("DELETE FROM memory_facts")
  suspend fun deleteAllFacts()
}
