package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "messages",
  foreignKeys = [
    ForeignKey(
      entity = ConversationEntity::class,
      parentColumns = ["id"],
      childColumns = ["conversationId"],
      onDelete = ForeignKey.CASCADE,
    ),
  ],
  indices = [Index("conversationId")],
)
data class MessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val conversationId: Long,
  val role: String, // "user" | "assistant"
  val content: String,
  val modelUsed: String = "",
  val emotion: String = "neutral",
  val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val fact: String,
  val category: String = "geral",
  val createdAt: Long = System.currentTimeMillis(),
)
