package com.example.data.tavus

import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.TavusConversationSession
import com.example.domain.model.TavusPipelineMode
import com.example.domain.model.TavusReplicaInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP da camada nativa/backend para a API Tavus v2 (https://tavusapi.com/v2)
 * ou para o proxy backend seguro (/api/tavus/...).
 *
 * As chaves da Tavus e da OpenRouter nunca são enviadas ao WebView/JS/HTML.
 */
class TavusClient {
  companion object {
    const val TAVUS_BASE_URL = "https://tavusapi.com/v2"
    const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
    const val DEFAULT_REPLICA_ID = "r4b03c679d42"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  /**
   * Valida obrigatoriamente o replica_id/face_id antes de criar sessões.
   * Se não existir ou estiver inacessível, retorna erro e nunca substitui por outro avatar.
   */
  suspend fun validateReplica(
    tavusApiKey: String,
    replicaId: String = DEFAULT_REPLICA_ID,
    backendBaseUrl: String = "",
  ): Result<TavusReplicaInfo> = withContext(Dispatchers.IO) {
    val cleanId = replicaId.trim()
    if (cleanId.isBlank()) {
      return@withContext Result.failure(
        IllegalArgumentException("Identificador de réplica Tavus não informado.")
      )
    }

    val cleanBackend = backendBaseUrl.trim().trimEnd('/')
    if (cleanBackend.isNotBlank()) {
      return@withContext validateReplicaViaBackend(cleanBackend, cleanId)
    }

    if (tavusApiKey.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException(
          "Chave TAVUS_API_KEY não configurada nos Segredos do AI Studio (nem URL de backend seguro). Configure TAVUS_API_KEY ou um backend proxy para validar a réplica $cleanId."
        )
      )
    }

    runCatching {
      // Consulta /v2/replicas/{id} e, se necessário, /v2/faces/{id} (alias da API v2)
      val primaryReq = Request.Builder()
        .url("$TAVUS_BASE_URL/replicas/$cleanId")
        .get()
        .header("x-api-key", tavusApiKey.trim())
        .build()

      client.newCall(primaryReq).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (resp.isSuccessful) {
          return@runCatching parseReplicaJson(cleanId, JSONObject(body))
        }
        if (resp.code == 404) {
          val faceReq = Request.Builder()
            .url("$TAVUS_BASE_URL/faces/$cleanId")
            .get()
            .header("x-api-key", tavusApiKey.trim())
            .build()
          client.newCall(faceReq).execute().use { faceResp ->
            val faceBody = faceResp.body?.string().orEmpty()
            if (faceResp.isSuccessful) {
              return@runCatching parseReplicaJson(cleanId, JSONObject(faceBody))
            }
            throw IOException(
              "Réplica Tavus '$cleanId' não encontrada ou inacessível nesta conta (${faceResp.code}). Nenhuma substituição automática foi aplicada."
            )
          }
        }
        throw IOException(extractTavusError(body, resp.code, cleanId))
      }
    }
  }

  private fun validateReplicaViaBackend(
    backendBaseUrl: String,
    replicaId: String,
  ): Result<TavusReplicaInfo> = runCatching {
    val req = Request.Builder()
      .url("$backendBaseUrl/api/tavus/replicas/$replicaId/validate")
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IOException(extractTavusError(body, resp.code, replicaId))
      }
      parseReplicaJson(replicaId, JSONObject(body))
    }
  }

  suspend fun testConnection(
    tavusApiKey: String,
    replicaId: String = DEFAULT_REPLICA_ID,
    backendBaseUrl: String = "",
  ): ConnectionTestResult = withContext(Dispatchers.IO) {
    val validation = validateReplica(tavusApiKey, replicaId, backendBaseUrl)
    validation.fold(
      onSuccess = { info ->
        if (!info.isReady) {
          ConnectionTestResult(
            success = false,
            message = "Réplica '${info.replicaId}' encontrada (${info.replicaName}), porém está com status '${info.status}' e indisponível para CVI.",
          )
        } else {
          ConnectionTestResult(
            success = true,
            message = "Réplica Tavus '${info.replicaId}' (${info.replicaName}) verificada e pronta para CVI em português!",
            remainingCredits = "Plano gratuito: ~20-25 min CVI / 1 sessão simultânea",
          )
        }
      },
      onFailure = { err ->
        ConnectionTestResult(
          success = false,
          message = err.localizedMessage ?: "Falha ao validar réplica Tavus '$replicaId'.",
        )
      }
    )
  }

  suspend fun startConversation(
    tavusApiKey: String,
    openRouterApiKey: String,
    chatModelId: String,
    replicaId: String = DEFAULT_REPLICA_ID,
    personaName: String,
    systemPrompt: String,
    preferredMode: TavusPipelineMode,
    voiceId: String = "",
    customGreeting: String = "Olá! Que bom falar com você. Como posso ajudar hoje?",
    backendBaseUrl: String = "",
  ): Result<TavusConversationSession> = withContext(Dispatchers.IO) {
    val cleanReplica = replicaId.trim()
    val cleanBackend = backendBaseUrl.trim().trimEnd('/')

    // 1. Verificação obrigatória do replica_id antes de iniciar sessão
    val replicaInfo = validateReplica(tavusApiKey, cleanReplica, cleanBackend)
      .getOrElse { return@withContext Result.failure(it) }

    if (!replicaInfo.isReady) {
      return@withContext Result.failure(
        IllegalStateException(
          "A réplica '$cleanReplica' (${replicaInfo.replicaName}) está com status '${replicaInfo.status}' e não pode iniciar conversa agora."
        )
      )
    }

    if (cleanBackend.isNotBlank()) {
      return@withContext startConversationViaBackend(
        backendBaseUrl = cleanBackend,
        replicaId = cleanReplica,
        personaName = personaName,
        systemPrompt = systemPrompt,
        chatModelId = chatModelId,
        preferredMode = preferredMode,
        voiceId = voiceId,
        customGreeting = customGreeting,
      )
    }

    if (tavusApiKey.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException("Chave TAVUS_API_KEY ausente. Configure nos Segredos do AI Studio.")
      )
    }
    if (openRouterApiKey.isBlank()) {
      return@withContext Result.failure(
        IllegalStateException("Chave OPENROUTER_API_KEY ausente. A OpenRouter é obrigatória como cérebro da assistente.")
      )
    }

    runCatching {
      var effectiveMode = preferredMode
      val personaId = if (preferredMode == TavusPipelineMode.CUSTOM_LLM_FULL) {
        val customResult = createPersona(
          tavusApiKey = tavusApiKey,
          replicaId = cleanReplica,
          personaName = personaName,
          systemPrompt = systemPrompt,
          pipelineMode = TavusPipelineMode.CUSTOM_LLM_FULL,
          openRouterApiKey = openRouterApiKey,
          chatModelId = chatModelId,
          voiceId = voiceId,
        )
        customResult.getOrElse { err ->
          // Se o plano Tavus bloquear Custom LLM na camada PAL, usamos fluxo externo OpenRouter + Tavus Echo
          // Nunca substituímos pelo LLM padrão da Tavus!
          val msg = err.localizedMessage.orEmpty()
          if (msg.contains("402") || msg.contains("403") || msg.contains("400") || msg.contains("llm", ignoreCase = true)) {
            effectiveMode = TavusPipelineMode.EXTERNAL_OPENROUTER_ECHO
            createPersona(
              tavusApiKey = tavusApiKey,
              replicaId = cleanReplica,
              personaName = "$personaName (Echo)",
              systemPrompt = systemPrompt,
              pipelineMode = TavusPipelineMode.EXTERNAL_OPENROUTER_ECHO,
              openRouterApiKey = openRouterApiKey,
              chatModelId = chatModelId,
              voiceId = voiceId,
            ).getOrThrow()
          } else {
            throw err
          }
        }
      } else {
        createPersona(
          tavusApiKey = tavusApiKey,
          replicaId = cleanReplica,
          personaName = "$personaName (Echo)",
          systemPrompt = systemPrompt,
          pipelineMode = TavusPipelineMode.EXTERNAL_OPENROUTER_ECHO,
          openRouterApiKey = openRouterApiKey,
          chatModelId = chatModelId,
          voiceId = voiceId,
        ).getOrThrow()
      }

      val convPayload = JSONObject().apply {
        put("replica_id", cleanReplica)
        put("persona_id", personaId)
        put("conversation_name", "Aura pt-BR ($personaName)")
        if (effectiveMode == TavusPipelineMode.CUSTOM_LLM_FULL && customGreeting.isNotBlank()) {
          put("custom_greeting", customGreeting)
        }
        put(
          "properties",
          JSONObject().apply {
            put("languages", JSONArray(listOf("pt")))
            put("max_call_duration", 600)
          }
        )
      }

      val convReq = Request.Builder()
        .url("$TAVUS_BASE_URL/conversations")
        .post(convPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
        .header("x-api-key", tavusApiKey.trim())
        .build()

      client.newCall(convReq).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IOException(extractTavusError(body, resp.code, cleanReplica))
        }
        val json = JSONObject(body)
        val convId = json.optString("conversation_id")
        val convUrl = json.optString("conversation_url")
        if (convId.isBlank() || convUrl.isBlank()) {
          throw IOException("Resposta inválida da Tavus ao criar conversa.")
        }
        TavusConversationSession(
          conversationId = convId,
          conversationUrl = convUrl,
          personaId = personaId,
          replicaId = cleanReplica,
          pipelineMode = effectiveMode,
        )
      }
    }
  }

  private fun createPersona(
    tavusApiKey: String,
    replicaId: String,
    personaName: String,
    systemPrompt: String,
    pipelineMode: TavusPipelineMode,
    openRouterApiKey: String,
    chatModelId: String,
    voiceId: String,
  ): Result<String> = runCatching {
    val layers = JSONObject().apply {
      if (pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL) {
        val effectiveModel = chatModelId.ifBlank { "google/gemini-2.0-flash-exp:free" }
        put(
          "llm",
          JSONObject().apply {
            put("model", effectiveModel)
            put("base_url", OPENROUTER_BASE_URL)
            put("api_key", openRouterApiKey.trim())
            put("speculative_inference", true)
          }
        )
        put(
          "stt",
          JSONObject().apply {
            put("stt_engine", "tavus-auto")
          }
        )
      }
      put(
        "tts",
        JSONObject().apply {
          put("tts_engine", "tavus-auto")
          if (voiceId.isNotBlank()) {
            put("voice_id", voiceId.trim())
          }
        }
      )
    }

    val payload = JSONObject().apply {
      put("persona_name", personaName)
      put("default_replica_id", replicaId)
      put("pipeline_mode", pipelineMode.apiValue)
      if (pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL) {
        put("system_prompt", systemPrompt)
      }
      put("layers", layers)
    }

    val req = Request.Builder()
      .url("$TAVUS_BASE_URL/personas")
      .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
      .header("x-api-key", tavusApiKey.trim())
      .build()

    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IOException(extractTavusError(body, resp.code, replicaId))
      }
      val json = JSONObject(body)
      val id = json.optString("persona_id").ifBlank { json.optString("pal_id") }
      if (id.isBlank()) throw IOException("Tavus não retornou persona_id válido.")
      id
    }
  }

  private fun startConversationViaBackend(
    backendBaseUrl: String,
    replicaId: String,
    personaName: String,
    systemPrompt: String,
    chatModelId: String,
    preferredMode: TavusPipelineMode,
    voiceId: String,
    customGreeting: String,
  ): Result<TavusConversationSession> = runCatching {
    val payload = JSONObject().apply {
      put("replica_id", replicaId)
      put("persona_name", personaName)
      put("system_prompt", systemPrompt)
      put("chat_model_id", chatModelId)
      put("pipeline_mode", preferredMode.apiValue)
      put("voice_id", voiceId)
      put("custom_greeting", customGreeting)
      put("languages", JSONArray(listOf("pt")))
    }
    val req = Request.Builder()
      .url("$backendBaseUrl/api/tavus/conversations/start")
      .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
      .build()

    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IOException(extractTavusError(body, resp.code, replicaId))
      }
      val json = JSONObject(body)
      val convId = json.optString("conversation_id")
      val convUrl = json.optString("conversation_url")
      val personaId = json.optString("persona_id")
      val modeStr = json.optString("pipeline_mode", preferredMode.apiValue)
      val effectiveMode = if (modeStr == TavusPipelineMode.EXTERNAL_OPENROUTER_ECHO.apiValue) {
        TavusPipelineMode.EXTERNAL_OPENROUTER_ECHO
      } else {
        TavusPipelineMode.CUSTOM_LLM_FULL
      }
      if (convId.isBlank() || convUrl.isBlank()) {
        throw IOException("Backend retornou resposta incompleta ao iniciar sessão Tavus.")
      }
      TavusConversationSession(
        conversationId = convId,
        conversationUrl = convUrl,
        personaId = personaId,
        replicaId = replicaId,
        pipelineMode = effectiveMode,
      )
    }
  }

  suspend fun endConversation(
    tavusApiKey: String,
    conversationId: String,
    backendBaseUrl: String = "",
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (conversationId.isBlank()) return@withContext Result.success(Unit)
    val cleanBackend = backendBaseUrl.trim().trimEnd('/')
    runCatching {
      val req = if (cleanBackend.isNotBlank()) {
        val body = JSONObject().apply { put("conversation_id", conversationId) }
        Request.Builder()
          .url("$cleanBackend/api/tavus/conversations/end")
          .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
          .build()
      } else {
        if (tavusApiKey.isBlank()) return@runCatching
        Request.Builder()
          .url("$TAVUS_BASE_URL/conversations/$conversationId/end")
          .post("{}".toRequestBody(JSON_MEDIA_TYPE))
          .header("x-api-key", tavusApiKey.trim())
          .build()
      }

      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful && resp.code != 404) {
          val err = resp.body?.string().orEmpty()
          throw IOException(extractTavusError(err, resp.code, conversationId))
        }
      }
    }
  }

  private fun parseReplicaJson(expectedId: String, json: JSONObject): TavusReplicaInfo {
    val id = json.optString("replica_id").ifBlank { json.optString("face_id", expectedId) }
    val name = json.optString("replica_name")
      .ifBlank { json.optString("face_name") }
      .ifBlank { "Réplica Tavus $id" }
    val status = json.optString("status", "unknown").lowercase()
    val isReady = status in setOf("completed", "ready", "active", "available")
    return TavusReplicaInfo(
      replicaId = id,
      replicaName = name,
      status = status,
      isReady = isReady,
      thumbnailVideoUrl = json.optString("thumbnail_video_url").takeIf { it.isNotBlank() },
      defaultVoiceId = json.optString("default_voice_id").takeIf { it.isNotBlank() },
      modelName = json.optString("model_name").takeIf { it.isNotBlank() },
    )
  }

  private fun extractTavusError(body: String, code: Int, targetId: String): String {
    val msg = runCatching {
      val obj = JSONObject(body)
      obj.optString("message").ifBlank { obj.optString("error") }
    }.getOrNull()
    if (!msg.isNullOrBlank()) return "Tavus ($code): $msg"
    return when (code) {
      401, 403 -> "Chave TAVUS_API_KEY inválida ou sem permissão ($code) para acessar a réplica $targetId."
      402 -> "Limite de minutos ou recurso indisponível no plano atual da Tavus (402)."
      404 -> "Réplica '$targetId' não encontrada na conta Tavus configurada (404). Nenhuma substituição automática será feita."
      429 -> "Limite de sessões simultâneas ou taxa atingido na Tavus (429)."
      else -> "Erro Tavus HTTP $code"
    }
  }
}
