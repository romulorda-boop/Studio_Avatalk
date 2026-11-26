package com.example.domain.model

enum class AssistantState(val labelPt: String, val jsName: String) {
  IDLE("Aguardando", "idle"),
  LISTENING("Escutando", "listening"),
  THINKING("Pensando", "thinking"),
  SPEAKING("Falando", "speaking"),
  ERROR("Erro", "error"),
}

enum class TavusPipelineMode(val labelPt: String, val apiValue: String) {
  CUSTOM_LLM_FULL("OpenRouter via Camada LLM Tavus", "full"),
  EXTERNAL_OPENROUTER_ECHO("OpenRouter Externo + Tavus Echo", "echo"),
}

enum class TavusVideoFitMode(val labelPt: String, val jsName: String) {
  CONTAIN("Enquadramento Amplo", "contain"),
  COVER("Preencher Palco", "cover"),
}

enum class TavusSessionStatus(val labelPt: String) {
  IDLE("Sessão não iniciada"),
  VALIDATING_REPLICA("Validando réplica r4b03c679d42…"),
  CREATING_SESSION("Criando sessão Tavus CVI…"),
  CONNECTING_WEBRTC("Conectando WebRTC…"),
  ACTIVE("Sessão Tavus ativa"),
  ENDING("Encerrando sessão…"),
  ERROR("Erro na sessão Tavus"),
}

enum class ContinuousStatus {
  OFF,
  ACTIVE,
  PAUSED,
}

data class TavusReplicaInfo(
  val replicaId: String,
  val replicaName: String,
  val status: String,
  val isReady: Boolean,
  val thumbnailVideoUrl: String? = null,
  val defaultVoiceId: String? = null,
  val modelName: String? = null,
)

data class TavusConversationSession(
  val conversationId: String,
  val conversationUrl: String,
  val personaId: String,
  val replicaId: String,
  val pipelineMode: TavusPipelineMode,
)

data class AssistantPersonality(
  val name: String = "Clara",
  val traits: String = "Empática, inteligente, natural e acolhedora",
  val behavior: String = "Conversa de forma fluida como uma presença humana atenciosa, usando respostas concisas para diálogo por voz.",
  val communicationStyle: String = "Natural, expressiva, em português brasileiro coloquial e educado",
  val customInstructions: String = "Responda sempre em português brasileiro (pt-BR). Evite listas longas em conversas por voz; prefira frases naturais e expressivas.",
)

data class AppSettings(
  val openRouterApiKey: String = "",
  val tavusApiKeyConfigured: Boolean = false,
  val tavusBackendUrl: String = "",
  val tavusReplicaId: String = DEFAULT_TAVUS_REPLICA_ID,
  val tavusPipelineMode: TavusPipelineMode = TavusPipelineMode.CUSTOM_LLM_FULL,
  val tavusVoiceId: String = "",
  val videoFitMode: TavusVideoFitMode = TavusVideoFitMode.CONTAIN,
  val chatModelId: String = "",
  val sttModelId: String = "native-pt-br",
  val ttsModelId: String = "native-tts-pt-br",
  val ttsVoiceName: String = "",
  val speechRate: Float = 1.0f,
  val volume: Float = 0.9f,
  val memoryEnabled: Boolean = true,
  val personality: AssistantPersonality = AssistantPersonality(),
) {
  companion object {
    const val DEFAULT_TAVUS_REPLICA_ID = "r4b03c679d42"
  }
}

data class OpenRouterModelInfo(
  val id: String,
  val name: String,
  val description: String,
  val contextLength: Int,
  val isFree: Boolean,
  val promptPricePerMillion: Double,
  val completionPricePerMillion: Double,
  val supportsTextOutput: Boolean,
  val supportsAudioInput: Boolean,
  val supportsAudioOutput: Boolean,
  val modalityLabel: String,
)

data class ConnectionTestResult(
  val success: Boolean,
  val message: String,
  val keyLabel: String? = null,
  val remainingCredits: String? = null,
)

data class VisemeWeights(
  val sil: Float = 0f,
  val aa: Float = 0f,
  val E: Float = 0f,
  val I: Float = 0f,
  val O: Float = 0f,
  val U: Float = 0f,
  val FF: Float = 0f,
  val PP: Float = 0f,
)

