package com.example.data.gemini

import android.util.Log
import com.example.data.openrouter.ChatMessagePayload
import com.example.data.openrouter.ChatStreamEvent
import com.example.domain.model.AppSettings
import com.example.domain.model.ConnectionTestResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout

data class GeminiModelOption(
  val id: String,
  val displayName: String,
  val description: String,
  val isFreeTierFriendly: Boolean,
)

class GeminiAiClient {
  companion object {
    private const val TAG = "GeminiAiClient"
    private const val STREAM_TIMEOUT_MS = 60_000L
    private const val TEST_TIMEOUT_MS = 20_000L

    val SUPPORTED_MODELS = listOf(
      GeminiModelOption(
        id = AppSettings.DEFAULT_GEMINI_MODEL,
        displayName = "Gemini 3.8 Flash",
        description = "Modelo padrão gratuito, rápido e ideal para conversa em tempo real.",
        isFreeTierFriendly = true,
      ),
      GeminiModelOption(
        id = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash Lite",
        description = "Ultra leve com menor latência e economia de bateria no Moto G17.",
        isFreeTierFriendly = true,
      ),
      GeminiModelOption(
        id = "gemini-4-argon",
        displayName = "Gemini 4 Argon",
        description = "Raciocínio avançado (pode exigir faturamento Blaze no projeto Firebase).",
        isFreeTierFriendly = false,
      ),
    )

    fun normalizeModelId(rawId: String): String {
      val clean = rawId.trim()
      return if (SUPPORTED_MODELS.any { it.id == clean }) clean else AppSettings.DEFAULT_GEMINI_MODEL
    }
  }

  private fun createModel(modelId: String, systemPrompt: String?): GenerativeModel {
    val safeModelId = normalizeModelId(modelId)
    return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
      modelName = safeModelId,
      generationConfig = generationConfig {
        temperature = 0.7f
        maxOutputTokens = 768
      },
      systemInstruction = systemPrompt?.takeIf { it.isNotBlank() }?.let { prompt ->
        content { text(prompt) }
      },
    )
  }

  fun streamChatCompletion(
    modelId: String,
    systemPrompt: String,
    priorHistory: List<ChatMessagePayload>,
    userPrompt: String,
  ): Flow<ChatStreamEvent> = flow {
    val cleanUserPrompt = userPrompt.trim()
    if (cleanUserPrompt.isBlank()) {
      emit(ChatStreamEvent.Error("Mensagem vazia para o Gemini."))
      return@flow
    }

    val model = createModel(modelId, systemPrompt)
    val sanitizedHistory = sanitizeHistory(priorHistory)
    val accumulated = StringBuilder()

    try {
      withTimeout(STREAM_TIMEOUT_MS) {
        val responseStream = if (sanitizedHistory.isNotEmpty()) {
          val chat = model.startChat(history = sanitizedHistory)
          chat.sendMessageStream(cleanUserPrompt)
        } else {
          model.generateContentStream(cleanUserPrompt)
        }

        responseStream.collect { chunk ->
          val delta = chunk.text
          if (!delta.isNullOrEmpty()) {
            accumulated.append(delta)
            emit(ChatStreamEvent.DeltaText(delta))
          }
        }
      }

      val finalText = accumulated.toString().trim()
      if (finalText.isBlank()) {
        emit(ChatStreamEvent.Error("O Gemini não retornou texto na resposta."))
      } else {
        emit(ChatStreamEvent.Completed(finalText, normalizeModelId(modelId)))
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      Log.e(TAG, "Erro ao gerar streaming no Gemini ($modelId)", e)
      emit(ChatStreamEvent.Error(formatGeminiError(e)))
    }
  }.flowOn(Dispatchers.IO)

  suspend fun testConnection(modelId: String): ConnectionTestResult {
    val safeModel = normalizeModelId(modelId)
    return try {
      val response = withTimeout(TEST_TIMEOUT_MS) {
        val model = createModel(safeModel, systemPrompt = null)
        model.generateContent("Responda exatamente: Conexão Gemini ativa.")
      }
      val text = response.text?.trim().orEmpty()
      if (text.isNotBlank()) {
        ConnectionTestResult(
          success = true,
          message = "Gemini ($safeModel) conectado via Firebase AI Logic! Resposta: \"$text\"",
          keyLabel = "Firebase App Check",
          remainingCredits = "Sem API Key necessária no dispositivo",
        )
      } else {
        ConnectionTestResult(
          success = false,
          message = "Gemini respondeu sem conteúdo de texto.",
        )
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      Log.e(TAG, "Falha ao testar Gemini ($safeModel)", e)
      ConnectionTestResult(
        success = false,
        message = formatGeminiError(e),
      )
    }
  }

  private fun sanitizeHistory(messages: List<ChatMessagePayload>): List<Content> {
    val filtered = messages
      .filter { it.content.isNotBlank() && it.content.trim() != "…" && !it.content.startsWith("Erro:") }
      .filter { it.role == "user" || it.role == "assistant" || it.role == "model" }

    val merged = mutableListOf<Pair<String, String>>()
    for (msg in filtered) {
      val geminiRole = if (msg.role == "user") "user" else "model"
      val cleanContent = msg.content.trim()
      if (merged.isNotEmpty() && merged.last().first == geminiRole) {
        val prev = merged.removeAt(merged.lastIndex)
        merged.add(geminiRole to "${prev.second}\n$cleanContent")
      } else {
        merged.add(geminiRole to cleanContent)
      }
    }

    // Gemini chat history expects to start with user and end with model before sendMessageStream(userPrompt).
    while (merged.isNotEmpty() && merged.first().first != "user") {
      merged.removeAt(0)
    }
    while (merged.isNotEmpty() && merged.last().first != "model") {
      merged.removeAt(merged.lastIndex)
    }

    return merged.map { (role, text) ->
      content(role = role) { text(text) }
    }
  }

  private fun formatGeminiError(e: Exception): String {
    val raw = e.localizedMessage.orEmpty()
    return when {
      raw.contains("403") || raw.contains("App Check", ignoreCase = true) || raw.contains("attestation", ignoreCase = true) ->
        "Falha de verificação Firebase App Check (403). Confirme que o app foi compilado após o provisionamento do Firebase."
      raw.contains("429") || raw.contains("quota", ignoreCase = true) ->
        "Limite temporário de requisições do Gemini atingido. Tente novamente em instantes ou selecione gemini-3.5-flash-lite."
      raw.contains("billing", ignoreCase = true) ->
        "O modelo selecionado exige faturamento Blaze no projeto Firebase. Selecione Gemini 3.8 Flash."
      raw.isNotBlank() -> "Erro Gemini: $raw"
      else -> "Erro ao comunicar com o Gemini via Firebase AI Logic."
    }
  }
}
