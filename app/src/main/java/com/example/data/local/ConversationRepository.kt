package com.example.data.local

import kotlinx.coroutines.flow.Flow

class ConversationRepository(
  private val conversationDao: ConversationDao,
  private val messageDao: MessageDao,
  private val memoryDao: MemoryDao,
) {
  val conversations: Flow<List<ConversationEntity>> = conversationDao.getAllConversations()
  val memories: Flow<List<MemoryFactEntity>> = memoryDao.getAllFacts()

  fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
    messageDao.getMessagesForConversation(conversationId)

  suspend fun getMessagesSnapshot(conversationId: Long): List<MessageEntity> =
    messageDao.getMessagesSnapshot(conversationId)

  suspend fun createConversation(title: String = "Nova conversa"): Long =
    conversationDao.insertConversation(ConversationEntity(title = title))

  suspend fun updateConversationTitle(id: Long, title: String) {
    conversationDao.updateTitleAndTimestamp(id, title, System.currentTimeMillis())
  }

  suspend fun deleteConversation(id: Long) {
    conversationDao.deleteConversation(id)
  }

  suspend fun addMessage(
    conversationId: Long,
    role: String,
    content: String,
    modelUsed: String = "",
    emotion: String = "neutral",
  ): Long {
    val msgId = messageDao.insertMessage(
      MessageEntity(
        conversationId = conversationId,
        role = role,
        content = content,
        modelUsed = modelUsed,
        emotion = emotion,
      )
    )
    conversationDao.updateTimestamp(conversationId, System.currentTimeMillis())
    return msgId
  }

  suspend fun updateMessage(id: Long, content: String, emotion: String) {
    messageDao.updateMessageContent(id, content, emotion)
  }

  suspend fun getRecentMemoryFacts(limit: Int = 20): List<MemoryFactEntity> =
    memoryDao.getRecentFacts(limit)

  suspend fun addMemoryFact(fact: String, category: String = "contexto") {
    val trimmed = fact.trim()
    if (trimmed.isNotBlank()) {
      memoryDao.insertFact(MemoryFactEntity(fact = trimmed, category = category))
    }
  }

  suspend fun deleteMemoryFact(id: Long) {
    memoryDao.deleteFact(id)
  }

  suspend fun wipeAllData() {
    messageDao.deleteAllMessages()
    conversationDao.deleteAllConversations()
    memoryDao.deleteAllFacts()
  }
}
