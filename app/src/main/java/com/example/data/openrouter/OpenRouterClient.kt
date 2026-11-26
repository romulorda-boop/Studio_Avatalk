package com.example.data.openrouter

import android.util.Base64
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.OpenRouterModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ChatMessagePayload(
  val role: String,
  val content: String,
)

sealed interface ChatStreamEvent {
  data class DeltaText(val text: String) : ChatStreamEvent
  data class Completed(val fullText: String, val modelUsed: String) : ChatStreamEvent
  data class Error(val message: String) : ChatStreamEvent
}

data class OpenRouterAudioResult(
  val text: String,
  val audioBytes: ByteArray?,
  val audioFormat: String, // "wav" | "pcm16"
)

class OpenRouterClient {
  companion object {
    private const val BASE_URL = "https://openrouter.ai/api/v1"
    private const val REFERER = "https://aura3d.local"
    private const val APP_TITLE = "Aura 3D"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  suspend fun fetchModelsCatalog(apiKey: String? = null): Result<List<OpenRouterModelInfo>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val builder = Request.Builder()
          .url("$BASE_URL/models")
          .get()
          .header("HTTP-Referer", REFERER)
          .header("X-Title", APP_TITLE)
        if (!apiKey.isNullOrBlank()) {
          builder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        client.newCall(builder.build()).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            throw IOException(extractErrorMessage(body, response.code))
          }
          val root = JSONObject(body)
          val data = root.optJSONArray("data") ?: JSONArray()
          val models = ArrayList<OpenRouterModelInfo>(data.length())
          for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id")
            if (id.isBlank()) continue
            val name = item.optString("name", id)
            val description = item.optString("description", "")
            val contextLength = item.optInt("context_length", 4096)

            val pricing = item.optJSONObject("pricing")
            val promptPrice = parsePrice(pricing, "prompt")
            val completionPrice = parsePrice(pricing, "completion")
            val requestPrice = parsePrice(pricing, "request")
            val audioPrice = parsePrice(pricing, "audio")
            val imagePrice = parsePrice(pricing, "image")

            val isFree = promptPrice == 0.0 &&
              completionPrice == 0.0 &&
              requestPrice == 0.0 &&
              audioPrice == 0.0 &&
              imagePrice == 0.0 &&
              pricing != null

            val arch = item.optJSONObject("architecture")
            val modality = arch?.optString("modality", "").orEmpty()
            val inputModalities = parseStringList(arch?.optJSONArray("input_modalities"))
            val outputModalities = parseStringList(arch?.optJSONArray("output_modalities"))

            val supportsTextOutput =
              outputModalities.any { it.equals("text", ignoreCase = true) } ||
                modality.contains("->text", ignoreCase = true) ||
                outputModalities.isEmpty()

            val supportsAudioInput =
              inputModalities.any { it.equals("audio", ignoreCase = true) } ||
                modality.substringBefore("->", "").contains("audio", ignoreCase = true)

            val supportsAudioOutput =
              outputModalities.any { it.equals("audio", ignoreCase = true) } ||
                modality.substringAfter("->", "").contains("audio", ignoreCase = true)

            val modalityBadge = buildString {
              append(if (inputModalities.isNotEmpty()) inputModalities.joinToString("+") else "text")
              append(" → ")
              append(if (outputModalities.isNotEmpty()) outputModalities.joinToString("+") else "text")
            }

            models.add(
              OpenRouterModelInfo(
                id = id,
                name = name,
                description = description,
                contextLength = contextLength,
                isFree = isFree,
                promptPricePerMillion = promptPrice * 1_000_000.0,
                completionPricePerMillion = completionPrice * 1_000_000.0,
                supportsTextOutput = supportsTextOutput,
                supportsAudioInput = supportsAudioInput,
                supportsAudioOutput = supportsAudioOutput,
                modalityLabel = modalityBadge,
              )
            )
          }
          // Sort free models first, then alphabetically by name
          models.sortedWith(compareByDescending<OpenRouterModelInfo> { it.isFree }.thenBy { it.name })
        }
      }
    }

  fun pickBestDefaultFreeChatModel(models: List<OpenRouterModelInfo>): String {
    val freeChat = models.filter { it.isFree && it.supportsTextOutput }
    if (freeChat.isEmpty()) return ""
    val preferredKeywords = listOf(
      "gemini-2.0-flash",
      "llama-3.3-70b",
      "llama-3.1-8b",
      "qwen-2.5",
      "mistral",
      "gemma",
    )
    for (kw in preferredKeywords) {
      val match = freeChat.firstOrNull { it.id.contains(kw, ignoreCase = true) }
      if (match != null) return match.id
    }
    return freeChat.first().id
  }

  suspend fun testConnection(apiKey: String): ConnectionTestResult =
    withContext(Dispatchers.IO) {
      if (apiKey.isBlank()) {
        return@withContext ConnectionTestResult(
          success = false,
          message = "Informe sua OpenRouter API Key para testar a conexão.",
        )
      }
      runCatching {
        val req = Request.Builder()
          .url("$BASE_URL/key")
          .get()
          .header("Authorization", "Bearer ${apiKey.trim()}")
          .header("HTTP-Referer", REFERER)
          .header("X-Title", APP_TITLE)
          .build()

        client.newCall(req).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@withContext ConnectionTestResult(
              success = false,
              message = extractErrorMessage(body, resp.code),
            )
          }
          val data = JSONObject(body).optJSONObject("data")
          val label = data?.optString("label")?.takeIf { it.isNotBlank() }
          val limitRemaining = if (data != null && !data.isNull("limit_remaining")) {
            val rem = data.optDouble("limit_remaining", -1.0)
            if (rem >= 0.0) String.format("$%.4f", rem) else "Sem limite fixo"
          } else {
            "Plano gratuito / padrão"
          }
          val isFreeTier = data?.optBoolean("is_free_tier", true) ?: true
          ConnectionTestResult(
            success = true,
            message = if (isFreeTier) {
              "Conexão validada! Conta em nível gratuito — priorizando modelos grátis."
            } else {
              "Conexão validada com sucesso na OpenRouter."
            },
            keyLabel = label,
            remainingCredits = limitRemaining,
          )
        }
      }.getOrElse { err ->
        ConnectionTestResult(
          success = false,
          message = "Falha de rede ao conectar à OpenRouter: ${err.localizedMessage ?: "erro desconhecido"}",
        )
      }
    }

  fun streamChatCompletion(
    apiKey: String,
    modelId: String,
    messages: List<ChatMessagePayload>,
    temperature: Double = 0.72,
  ): Flow<ChatStreamEvent> = callbackFlow {
    var activeCall: Call? = null
    if (apiKey.isBlank()) {
      trySend(ChatStreamEvent.Error("API Key da OpenRouter não configurada. Acesse Configurações para informar sua chave."))
      close()
      return@callbackFlow
    }
    if (modelId.isBlank()) {
      trySend(ChatStreamEvent.Error("Nenhum modelo de conversa gratuito selecionado. Atualize o catálogo em Configurações."))
      close()
      return@callbackFlow
    }

    val msgArray = JSONArray().apply {
      messages.forEach { msg ->
        put(
          JSONObject().apply {
            put("role", msg.role)
            put("content", msg.content)
          }
        )
      }
    }
    val payload = JSONObject().apply {
      put("model", modelId)
      put("messages", msgArray)
      put("stream", true)
      put("temperature", temperature)
    }

    val request = Request.Builder()
      .url("$BASE_URL/chat/completions")
      .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
      .header("Authorization", "Bearer ${apiKey.trim()}")
      .header("HTTP-Referer", REFERER)
      .header("X-Title", APP_TITLE)
      .header("Accept", "text/event-stream")
      .build()

    val call = client.newCall(request)
    activeCall = call

    try {
      withContext(Dispatchers.IO) {
        call.execute().use { response ->
          if (!response.isSuccessful) {
            val errBody = response.body?.string().orEmpty()
            trySend(ChatStreamEvent.Error(extractErrorMessage(errBody, response.code)))
            close()
            return@withContext
          }
          val source = response.body?.source()
          if (source == null) {
            trySend(ChatStreamEvent.Error("Resposta vazia do servidor OpenRouter."))
            close()
            return@withContext
          }
          val fullBuilder = StringBuilder()
          while (!source.exhausted()) {
            val line = source.readUtf8Line() ?: break
            if (line.isBlank() || line.startsWith(":")) continue
            if (!line.startsWith("data:")) continue
            val dataStr = line.removePrefix("data:").trim()
            if (dataStr == "[DONE]") break

            val chunkJson = runCatching { JSONObject(dataStr) }.getOrNull() ?: continue
            val errObj = chunkJson.optJSONObject("error")
            if (errObj != null) {
              trySend(ChatStreamEvent.Error(errObj.optString("message", "Erro no streaming OpenRouter")))
              close()
              return@withContext
            }
            val choices = chunkJson.optJSONArray("choices") ?: continue
            if (choices.length() == 0) continue
            val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: continue
            val content = delta.optString("content", "")
            if (content.isNotEmpty()) {
              fullBuilder.append(content)
              trySend(ChatStreamEvent.DeltaText(content))
            }
          }
          trySend(ChatStreamEvent.Completed(fullBuilder.toString(), modelId))
          close()
        }
      }
    } catch (e: IOException) {
      if (!call.isCanceled()) {
        trySend(ChatStreamEvent.Error("Erro de conexão: ${e.localizedMessage ?: "falha na rede"}"))
      }
      close()
    } catch (e: Exception) {
      trySend(ChatStreamEvent.Error("Erro inesperado: ${e.localizedMessage ?: "erro"}"))
      close()
    }

    awaitClose {
      activeCall?.cancel()
    }
  }

  // Uses OpenRouter multimodal input_audio ONLY when the selected model supports audio input
  suspend fun transcribeWavAudio(
    apiKey: String,
    modelId: String,
    wavBytes: ByteArray,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
      val contentArr = JSONArray().apply {
        put(
          JSONObject().apply {
            put("type", "text")
            put("text", "Transcreva fielmente em português brasileiro (pt-BR) exatamente o que foi falado neste áudio. Retorne apenas a transcrição, sem comentários.")
          }
        )
        put(
          JSONObject().apply {
            put("type", "input_audio")
            put(
              "input_audio",
              JSONObject().apply {
                put("data", b64)
                put("format", "wav")
              }
            )
          }
        )
      }
      val payload = JSONObject().apply {
        put("model", modelId)
        put(
          "messages",
          JSONArray().apply {
            put(
              JSONObject().apply {
                put("role", "user")
                put("content", contentArr)
              }
            )
          }
        )
      }

      val request = Request.Builder()
        .url("$BASE_URL/chat/completions")
        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .header("Authorization", "Bearer ${apiKey.trim()}")
        .header("HTTP-Referer", REFERER)
        .header("X-Title", APP_TITLE)
        .build()

      client.newCall(request).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IOException(extractErrorMessage(body, resp.code))
        }
        val json = JSONObject(body)
        val text = json.optJSONArray("choices")
          ?.optJSONObject(0)
          ?.optJSONObject("message")
          ?.optString("content", "")
          ?.trim()
          .orEmpty()
        if (text.isBlank()) throw IOException("Transcrição vazia retornada pelo modelo.")
        text
      }
    }
  }

  // Uses OpenRouter audio output modality ONLY when the selected model supports audio output
  suspend fun generateSpeechFromText(
    apiKey: String,
    modelId: String,
    textToSpeak: String,
    voiceName: String = "alloy",
  ): Result<OpenRouterAudioResult> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = JSONObject().apply {
        put("model", modelId)
        put("modalities", JSONArray(listOf("text", "audio")))
        put(
          "audio",
          JSONObject().apply {
            put("voice", voiceName.ifBlank { "alloy" })
            put("format", "pcm16")
          }
        )
        put(
          "messages",
          JSONArray().apply {
            put(
              JSONObject().apply {
                put("role", "system")
                put("content", "Leia exatamente o texto fornecido em voz natural em português brasileiro (pt-BR), sem alterar palavras.")
              }
            )
            put(
              JSONObject().apply {
                put("role", "user")
                put("content", textToSpeak)
              }
            )
          }
        )
        put("stream", true)
      }

      val request = Request.Builder()
        .url("$BASE_URL/chat/completions")
        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .header("Authorization", "Bearer ${apiKey.trim()}")
        .header("HTTP-Referer", REFERER)
        .header("X-Title", APP_TITLE)
        .header("Accept", "text/event-stream")
        .build()

      client.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) {
          val errBody = resp.body?.string().orEmpty()
          throw IOException(extractErrorMessage(errBody, resp.code))
        }
        val source = resp.body?.source() ?: throw IOException("Corpo vazio.")
        val textOut = StringBuilder()
        val audioB64Out = StringBuilder()

        while (!source.exhausted()) {
          val line = source.readUtf8Line() ?: break
          if (!line.startsWith("data:")) continue
          val dataStr = line.removePrefix("data:").trim()
          if (dataStr == "[DONE]") break
          val obj = runCatching { JSONObject(dataStr) }.getOrNull() ?: continue
          val delta = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
          val t = delta.optString("content", "")
          if (t.isNotEmpty()) textOut.append(t)
          val audioObj = delta.optJSONObject("audio")
          val chunk = audioObj?.optString("data", "").orEmpty()
          if (chunk.isNotEmpty()) audioB64Out.append(chunk)
        }

        val audioBytes = if (audioB64Out.isNotEmpty()) {
          Base64.decode(audioB64Out.toString(), Base64.DEFAULT)
        } else {
          null
        }
        OpenRouterAudioResult(
          text = textOut.toString(),
          audioBytes = audioBytes,
          audioFormat = "pcm16",
        )
      }
    }
  }

  private fun parsePrice(pricing: JSONObject?, key: String): Double {
    if (pricing == null || pricing.isNull(key)) return 0.0
    val raw = pricing.optString(key, "0").trim()
    return raw.toDoubleOrNull() ?: 0.0
  }

  private fun parseStringList(arr: JSONArray?): List<String> {
    if (arr == null) return emptyList()
    val list = ArrayList<String>(arr.length())
    for (i in 0 until arr.length()) {
      val s = arr.optString(i)
      if (s.isNotBlank()) list.add(s)
    }
    return list
  }

  private fun extractErrorMessage(body: String, code: Int): String {
    val parsed = runCatching {
      JSONObject(body).optJSONObject("error")?.optString("message")
    }.getOrNull()
    if (!parsed.isNullOrBlank()) return "OpenRouter ($code): $parsed"
    return when (code) {
      401 -> "Chave API OpenRouter inválida ou expirada (401)."
      402 -> "Créditos insuficientes na OpenRouter para este modelo (402). Selecione um modelo gratuito."
      429 -> "Limite de requisições atingido (429). Aguarde alguns segundos ou troque o modelo gratuito."
      else -> "Erro OpenRouter HTTP $code"
    }
  }
}
