package com.example.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.security.KeystoreCrypto
import com.example.data.gemini.GeminiAiClient
import com.example.domain.model.AiProvider
import com.example.domain.model.AppSettings
import com.example.domain.model.AssistantPersonality
import com.example.domain.model.AvatarEngineMode
import com.example.domain.model.GraphicQualityMode
import com.example.domain.model.TavusPipelineMode
import com.example.domain.model.TavusVideoFitMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "aura_settings")

class SettingsRepository(private val context: Context) {
  private object Keys {
    val AI_PROVIDER = stringPreferencesKey("ai_provider")
    val GEMINI_MODEL_ID = stringPreferencesKey("gemini_model_id")
    val ENCRYPTED_API_KEY = stringPreferencesKey("encrypted_openrouter_key")
    val TAVUS_BACKEND_URL = stringPreferencesKey("tavus_backend_url")
    val TAVUS_REPLICA_ID = stringPreferencesKey("tavus_replica_id")
    val TAVUS_PIPELINE_MODE = stringPreferencesKey("tavus_pipeline_mode")
    val TAVUS_VOICE_ID = stringPreferencesKey("tavus_voice_id")
    val VIDEO_FIT_MODE = stringPreferencesKey("video_fit_mode")
    val AVATAR_MODE = stringPreferencesKey("avatar_mode")
    val GLB_MODEL_URL = stringPreferencesKey("glb_model_url")
    val GRAPHIC_QUALITY = stringPreferencesKey("graphic_quality")
    val AUTO_REDUCE_QUALITY = booleanPreferencesKey("auto_reduce_quality")
    val CHAT_MODEL_ID = stringPreferencesKey("chat_model_id")
    val STT_MODEL_ID = stringPreferencesKey("stt_model_id")
    val TTS_MODEL_ID = stringPreferencesKey("tts_model_id")
    val TTS_VOICE_NAME = stringPreferencesKey("tts_voice_name")
    val SPEECH_RATE = floatPreferencesKey("speech_rate")
    val VOLUME = floatPreferencesKey("volume")
    val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
    val PERSONA_NAME = stringPreferencesKey("persona_name")
    val PERSONA_TRAITS = stringPreferencesKey("persona_traits")
    val PERSONA_BEHAVIOR = stringPreferencesKey("persona_behavior")
    val PERSONA_STYLE = stringPreferencesKey("persona_style")
    val PERSONA_INSTRUCTIONS = stringPreferencesKey("persona_instructions")
    val ACTIVE_CONVERSATION_ID = longPreferencesKey("active_conversation_id")
  }

  fun getTavusApiKeyFromBuildConfig(): String =
    BuildConfig.TAVUS_API_KEY
      .takeIf { it.isNotBlank() && it != "MY_TAVUS_API_KEY" }
      .orEmpty()

  val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
    val encryptedKey = prefs[Keys.ENCRYPTED_API_KEY].orEmpty()
    val storedKey = if (encryptedKey.isNotBlank()) KeystoreCrypto.decrypt(encryptedKey) else ""
    val fallbackBuildKey = BuildConfig.OPENROUTER_API_KEY
      .takeIf { it.isNotBlank() && it != "MY_OPENROUTER_API_KEY" }
      .orEmpty()
    val effectiveOpenRouterKey = storedKey.ifBlank { fallbackBuildKey }

    val pipelineMode = runCatching {
      TavusPipelineMode.valueOf(prefs[Keys.TAVUS_PIPELINE_MODE] ?: TavusPipelineMode.CUSTOM_LLM_FULL.name)
    }.getOrDefault(TavusPipelineMode.CUSTOM_LLM_FULL)

    val fitMode = runCatching {
      TavusVideoFitMode.valueOf(prefs[Keys.VIDEO_FIT_MODE] ?: TavusVideoFitMode.CONTAIN.name)
    }.getOrDefault(TavusVideoFitMode.CONTAIN)

    val graphicQuality = runCatching {
      GraphicQualityMode.valueOf(prefs[Keys.GRAPHIC_QUALITY] ?: GraphicQualityMode.ECONOMIC.name)
    }.getOrDefault(GraphicQualityMode.ECONOMIC)

    val aiProvider = runCatching {
      AiProvider.valueOf(prefs[Keys.AI_PROVIDER] ?: AiProvider.GEMINI_FIREBASE.name)
    }.getOrDefault(AiProvider.GEMINI_FIREBASE)

    val geminiModelId = GeminiAiClient.normalizeModelId(
      prefs[Keys.GEMINI_MODEL_ID] ?: AppSettings.DEFAULT_GEMINI_MODEL,
    )

    val defaultPersonality = AssistantPersonality()
    AppSettings(
      aiProvider = aiProvider,
      geminiModelId = geminiModelId,
      openRouterApiKey = effectiveOpenRouterKey,
      tavusApiKeyConfigured = false,
      tavusBackendUrl = prefs[Keys.TAVUS_BACKEND_URL].orEmpty(),
      tavusReplicaId = prefs[Keys.TAVUS_REPLICA_ID]?.takeIf { it.isNotBlank() }
        ?: AppSettings.DEFAULT_TAVUS_REPLICA_ID,
      tavusPipelineMode = pipelineMode,
      tavusVoiceId = prefs[Keys.TAVUS_VOICE_ID].orEmpty(),
      videoFitMode = fitMode,
      avatarMode = AvatarEngineMode.AVATAR_2D_ANIME,
      glbModelUrl = prefs[Keys.GLB_MODEL_URL].orEmpty(),
      graphicQuality = graphicQuality,
      autoReduceQuality = prefs[Keys.AUTO_REDUCE_QUALITY] ?: true,
      chatModelId = prefs[Keys.CHAT_MODEL_ID].orEmpty(),
      sttModelId = prefs[Keys.STT_MODEL_ID] ?: "native-pt-br",
      ttsModelId = prefs[Keys.TTS_MODEL_ID] ?: "native-tts-pt-br",
      ttsVoiceName = prefs[Keys.TTS_VOICE_NAME].orEmpty(),
      speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
      volume = prefs[Keys.VOLUME] ?: 0.9f,
      memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
      personality = AssistantPersonality(
        name = prefs[Keys.PERSONA_NAME]?.takeIf { it.isNotBlank() } ?: defaultPersonality.name,
        traits = prefs[Keys.PERSONA_TRAITS]?.takeIf { it.isNotBlank() } ?: defaultPersonality.traits,
        behavior = prefs[Keys.PERSONA_BEHAVIOR]?.takeIf { it.isNotBlank() } ?: defaultPersonality.behavior,
        communicationStyle = prefs[Keys.PERSONA_STYLE]?.takeIf { it.isNotBlank() } ?: defaultPersonality.communicationStyle,
        customInstructions = prefs[Keys.PERSONA_INSTRUCTIONS]?.takeIf { it.isNotBlank() } ?: defaultPersonality.customInstructions,
      ),
    )
  }

  val activeConversationIdFlow: Flow<Long?> = context.settingsDataStore.data.map { prefs ->
    prefs[Keys.ACTIVE_CONVERSATION_ID]
  }

  suspend fun setActiveConversationId(id: Long) {
    context.settingsDataStore.edit { it[Keys.ACTIVE_CONVERSATION_ID] = id }
  }

  suspend fun setAiProvider(provider: AiProvider) {
    context.settingsDataStore.edit { it[Keys.AI_PROVIDER] = provider.name }
  }

  suspend fun setGeminiModelId(modelId: String) {
    context.settingsDataStore.edit {
      it[Keys.GEMINI_MODEL_ID] = GeminiAiClient.normalizeModelId(modelId)
    }
  }

  suspend fun saveApiKey(rawKey: String) {
    context.settingsDataStore.edit { prefs ->
      if (rawKey.isBlank()) {
        prefs.remove(Keys.ENCRYPTED_API_KEY)
      } else {
        prefs[Keys.ENCRYPTED_API_KEY] = KeystoreCrypto.encrypt(rawKey.trim())
      }
    }
  }

  suspend fun setTavusBackendUrl(url: String) {
    context.settingsDataStore.edit { it[Keys.TAVUS_BACKEND_URL] = url.trim() }
  }

  suspend fun setTavusReplicaId(replicaId: String) {
    context.settingsDataStore.edit {
      it[Keys.TAVUS_REPLICA_ID] = replicaId.trim().ifBlank { AppSettings.DEFAULT_TAVUS_REPLICA_ID }
    }
  }

  suspend fun setTavusPipelineMode(mode: TavusPipelineMode) {
    context.settingsDataStore.edit { it[Keys.TAVUS_PIPELINE_MODE] = mode.name }
  }

  suspend fun setTavusVoiceId(voiceId: String) {
    context.settingsDataStore.edit { it[Keys.TAVUS_VOICE_ID] = voiceId.trim() }
  }

  suspend fun setVideoFitMode(mode: TavusVideoFitMode) {
    context.settingsDataStore.edit { it[Keys.VIDEO_FIT_MODE] = mode.name }
  }

  suspend fun setAvatarMode(mode: AvatarEngineMode) {
    context.settingsDataStore.edit { it[Keys.AVATAR_MODE] = mode.name }
  }

  suspend fun setGlbModelUrl(url: String) {
    context.settingsDataStore.edit { it[Keys.GLB_MODEL_URL] = url.trim() }
  }

  suspend fun setGraphicQuality(quality: GraphicQualityMode) {
    context.settingsDataStore.edit { it[Keys.GRAPHIC_QUALITY] = quality.name }
  }

  suspend fun setAutoReduceQuality(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.AUTO_REDUCE_QUALITY] = enabled }
  }

  suspend fun setChatModel(modelId: String) {
    context.settingsDataStore.edit { it[Keys.CHAT_MODEL_ID] = modelId }
  }

  suspend fun setSttModel(modelId: String) {
    context.settingsDataStore.edit { it[Keys.STT_MODEL_ID] = modelId }
  }

  suspend fun setTtsModel(modelId: String) {
    context.settingsDataStore.edit { it[Keys.TTS_MODEL_ID] = modelId }
  }

  suspend fun setTtsVoiceName(voiceName: String) {
    context.settingsDataStore.edit { it[Keys.TTS_VOICE_NAME] = voiceName }
  }

  suspend fun setSpeechRate(rate: Float) {
    context.settingsDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
  }

  suspend fun setVolume(volume: Float) {
    context.settingsDataStore.edit { it[Keys.VOLUME] = volume.coerceIn(0f, 1f) }
  }

  suspend fun setMemoryEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[Keys.MEMORY_ENABLED] = enabled }
  }

  suspend fun savePersonality(p: AssistantPersonality) {
    context.settingsDataStore.edit { prefs ->
      prefs[Keys.PERSONA_NAME] = p.name.trim().ifBlank { "Clara" }
      prefs[Keys.PERSONA_TRAITS] = p.traits.trim()
      prefs[Keys.PERSONA_BEHAVIOR] = p.behavior.trim()
      prefs[Keys.PERSONA_STYLE] = p.communicationStyle.trim()
      prefs[Keys.PERSONA_INSTRUCTIONS] = p.customInstructions.trim()
    }
  }

  suspend fun clearAllSettings() {
    context.settingsDataStore.edit { it.clear() }
  }
}
