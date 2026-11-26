package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AuraDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.ConversationRepository
import com.example.data.local.MemoryFactEntity
import com.example.data.local.MessageEntity
import com.example.data.openrouter.ChatMessagePayload
import com.example.data.openrouter.ChatStreamEvent
import com.example.data.openrouter.OpenRouterClient
import com.example.data.settings.SettingsRepository
import com.example.data.tavus.TavusClient
import com.example.domain.model.AppSettings
import com.example.domain.model.AssistantPersonality
import com.example.domain.model.AssistantState
import com.example.domain.model.AvatarEmotion
import com.example.domain.model.AvatarEngineMode
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.ContinuousStatus
import com.example.domain.model.GraphicQualityMode
import com.example.domain.model.OpenRouterModelInfo
import com.example.domain.model.TavusConversationSession
import com.example.domain.model.TavusPipelineMode
import com.example.domain.model.TavusReplicaInfo
import com.example.domain.model.TavusSessionStatus
import com.example.domain.model.TavusVideoFitMode
import com.example.domain.model.VisemeWeights
import com.example.voice.TtsAudioPlayer
import com.example.voice.VoiceInputManager
import com.example.voice.VoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AvatarJsCommand {
  data class SetState(val state: AssistantState) : AvatarJsCommand
  data class SetAvatarMode(val mode: AvatarEngineMode) : AvatarJsCommand
  data class SetQuality(val quality: GraphicQualityMode) : AvatarJsCommand
  data class SetEmotion(val emotion: AvatarEmotion) : AvatarJsCommand
  data class SetVisemes(val weights: VisemeWeights) : AvatarJsCommand
  data class LoadGlbModel(val url: String) : AvatarJsCommand
  data class JoinTavusRoom(
    val conversationUrl: String,
    val conversationId: String,
    val pipelineMode: String,
  ) : AvatarJsCommand
  data object LeaveTavusRoom : AvatarJsCommand
  data class SendTavusRespond(val text: String) : AvatarJsCommand
  data class SendTavusEcho(val text: String) : AvatarJsCommand
  data object SendTavusInterrupt : AvatarJsCommand
  data class SetMicMuted(val muted: Boolean) : AvatarJsCommand
  data class SetVolume(val volume: Float) : AvatarJsCommand
  data class SetVideoFit(val mode: TavusVideoFitMode) : AvatarJsCommand
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuraViewModel(application: Application) : AndroidViewModel(application) {
  private val db = AuraDatabase.getInstance(application)
  private val repository = ConversationRepository(
    db.conversationDao(),
    db.messageDao(),
    db.memoryDao(),
  )
  private val settingsRepo = SettingsRepository(application)
  private val openRouter = OpenRouterClient()
  private val tavusClient = TavusClient()

  val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
    .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

  val conversations: StateFlow<List<ConversationEntity>> = repository.conversations
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val memories: StateFlow<List<MemoryFactEntity>> = repository.memories
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _activeConversationId = MutableStateFlow<Long?>(null)
  val activeConversationId: StateFlow<Long?> = _activeConversationId.asStateFlow()

  val messages: StateFlow<List<MessageEntity>> = _activeConversationId
    .flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _assistantState = MutableStateFlow(AssistantState.IDLE)
  val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

  private val _continuousStatus = MutableStateFlow(ContinuousStatus.OFF)
  val continuousStatus: StateFlow<ContinuousStatus> = _continuousStatus.asStateFlow()

  private val _partialTranscript = MutableStateFlow("")
  val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

  private val _errorMessage = MutableStateFlow<String?>(null)
  val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

  private val _catalogModels = MutableStateFlow<List<OpenRouterModelInfo>>(emptyList())
  val catalogModels: StateFlow<List<OpenRouterModelInfo>> = _catalogModels.asStateFlow()

  private val _isLoadingModels = MutableStateFlow(false)
  val isLoadingModels: StateFlow<Boolean> = _isLoadingModels.asStateFlow()

  private val _connectionTestResult = MutableStateFlow<ConnectionTestResult?>(null)
  val connectionTestResult: StateFlow<ConnectionTestResult?> = _connectionTestResult.asStateFlow()

  private val _isTestingConnection = MutableStateFlow(false)
  val isTestingConnection: StateFlow<Boolean> = _isTestingConnection.asStateFlow()

  private val _tavusConnectionResult = MutableStateFlow<ConnectionTestResult?>(null)
  val tavusConnectionResult: StateFlow<ConnectionTestResult?> = _tavusConnectionResult.asStateFlow()

  private val _isTestingTavus = MutableStateFlow(false)
  val isTestingTavus: StateFlow<Boolean> = _isTestingTavus.asStateFlow()

  private val _validatedReplica = MutableStateFlow<TavusReplicaInfo?>(null)
  val validatedReplica: StateFlow<TavusReplicaInfo?> = _validatedReplica.asStateFlow()

  private val _tavusSessionStatus = MutableStateFlow(TavusSessionStatus.IDLE)
  val tavusSessionStatus: StateFlow<TavusSessionStatus> = _tavusSessionStatus.asStateFlow()

  private val _activeTavusSession = MutableStateFlow<TavusConversationSession?>(null)
  val activeTavusSession: StateFlow<TavusConversationSession?> = _activeTavusSession.asStateFlow()

  private val _tavusVideoResolution = MutableStateFlow("")
  val tavusVideoResolution: StateFlow<String> = _tavusVideoResolution.asStateFlow()

  private val _webrtcMicMuted = MutableStateFlow(false)
  val webrtcMicMuted: StateFlow<Boolean> = _webrtcMicMuted.asStateFlow()

  private val _glbLoaded = MutableStateFlow(false)
  val glbLoaded: StateFlow<Boolean> = _glbLoaded.asStateFlow()

  private val _glbStatusMessage = MutableStateFlow("")
  val glbStatusMessage: StateFlow<String> = _glbStatusMessage.asStateFlow()

  private val _avatarFps = MutableStateFlow(0)
  val avatarFps: StateFlow<Int> = _avatarFps.asStateFlow()

  private val _avatarReady = MutableStateFlow(false)
  val avatarReady: StateFlow<Boolean> = _avatarReady.asStateFlow()

  private val _avatarCommands = MutableSharedFlow<AvatarJsCommand>(extraBufferCapacity = 128)
  val avatarCommands = _avatarCommands.asSharedFlow()

  private val ttsPlayer = TtsAudioPlayer(
    context = application,
    openRouterClient = openRouter,
    scope = viewModelScope,
    onVisemeFrame = { weights ->
      if (_activeTavusSession.value == null) {
        _avatarCommands.tryEmit(AvatarJsCommand.SetVisemes(weights))
      }
    },
    onSpeakingStateChanged = { speaking ->
      voiceInput.setEchoMuted(speaking)
      if (speaking && _activeTavusSession.value == null) {
        setAssistantState(AssistantState.SPEAKING)
      }
    },
  )

  val availableVoices: StateFlow<List<VoiceOption>> = ttsPlayer.availableVoices
  val ttsEngineStatus: StateFlow<String> = ttsPlayer.ttsEngineStatus

  private val voiceInput = VoiceInputManager(
    context = application,
    openRouterClient = openRouter,
    scope = viewModelScope,
    onTranscriptFinal = { transcript ->
      _partialTranscript.value = ""
      handleVoiceTranscript(transcript)
    },
    onTranscriptPartial = { partial ->
      _partialTranscript.value = partial
    },
    onError = { err ->
      _partialTranscript.value = ""
      reportError(err)
      if (_continuousStatus.value == ContinuousStatus.ACTIVE) {
        _continuousStatus.value = ContinuousStatus.PAUSED
      }
    },
  )

  val micLevel: StateFlow<Float> = voiceInput.micLevel

  private var activeGenerationJob: Job? = null
  private var consecutiveEmptyCount = 0
  private var lastSavedUserText: String = ""
  private var lastSavedUserTimestamp: Long = 0L

  init {
    viewModelScope.launch {
      val savedId = settingsRepo.activeConversationIdFlow.first()
      val list = repository.conversations.first()
      val targetId = when {
        savedId != null && list.any { it.id == savedId } -> savedId
        list.isNotEmpty() -> list.first().id
        else -> repository.createConversation("Conversa com Clara")
      }
      _activeConversationId.value = targetId
      settingsRepo.setActiveConversationId(targetId)
    }

    refreshModelCatalog()
  }

  // --- Tavus WebRTC Stage Bridge Callbacks ---

  fun onAvatarReady() {
    _avatarReady.value = true
    val cur = settings.value
    _avatarCommands.tryEmit(AvatarJsCommand.SetVolume(cur.volume))
    _avatarCommands.tryEmit(AvatarJsCommand.SetVideoFit(cur.videoFitMode))
    _avatarCommands.tryEmit(AvatarJsCommand.SetQuality(cur.graphicQuality))
    _avatarCommands.tryEmit(AvatarJsCommand.SetAvatarMode(cur.avatarMode))
    _avatarCommands.tryEmit(AvatarJsCommand.SetMicMuted(_webrtcMicMuted.value))
    _avatarCommands.tryEmit(AvatarJsCommand.SetState(_assistantState.value))
    if (cur.avatarMode == AvatarEngineMode.AVATAR_3D_REALISTIC && cur.glbModelUrl.isNotBlank()) {
      _avatarCommands.tryEmit(AvatarJsCommand.LoadGlbModel(cur.glbModelUrl))
    }
    _activeTavusSession.value?.let { session ->
      _avatarCommands.tryEmit(
        AvatarJsCommand.JoinTavusRoom(
          conversationUrl = session.conversationUrl,
          conversationId = session.conversationId,
          pipelineMode = session.pipelineMode.apiValue,
        )
      )
    }
  }

  fun onSessionJoined(conversationId: String) {
    _tavusSessionStatus.value = TavusSessionStatus.ACTIVE
    _errorMessage.value = null
    setAssistantState(AssistantState.IDLE)
  }

  fun onSessionLeft() {
    _tavusVideoResolution.value = ""
    if (_tavusSessionStatus.value != TavusSessionStatus.ERROR) {
      _tavusSessionStatus.value = TavusSessionStatus.IDLE
    }
    _activeTavusSession.value = null
    setAssistantState(AssistantState.IDLE)
  }

  fun onReplicaTrackReady(width: Int, height: Int) {
    if (width > 0 && height > 0) {
      _tavusVideoResolution.value = "${width}x$height"
    }
  }

  fun onTavusSpeakingChanged(role: String, isSpeaking: Boolean) {
    val normRole = role.lowercase()
    if (normRole == "pal" || normRole == "replica") {
      if (isSpeaking) {
        setAssistantState(AssistantState.SPEAKING)
      } else {
        val next = if (_continuousStatus.value == ContinuousStatus.ACTIVE &&
          _activeTavusSession.value?.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL
        ) {
          AssistantState.LISTENING
        } else {
          AssistantState.IDLE
        }
        setAssistantState(next)
      }
    } else if (normRole == "user") {
      setAssistantState(if (isSpeaking) AssistantState.LISTENING else AssistantState.THINKING)
    }
  }

  fun onTavusUtterance(role: String, text: String, isFinal: Boolean) {
    val clean = text.trim()
    if (clean.isBlank()) return
    val normRole = role.lowercase()

    if (!isFinal) {
      if (normRole == "user") {
        _partialTranscript.value = clean
      }
      return
    }

    if (normRole == "user") {
      _partialTranscript.value = ""
      viewModelScope.launch {
        val now = System.currentTimeMillis()
        // Deduplicate if typed text was already saved right before respond event
        if (clean == lastSavedUserText && now - lastSavedUserTimestamp < 4000L) {
          return@launch
        }
        val convId = ensureActiveConversation()
        saveUserMessageToDb(convId, clean)
      }
    } else if (normRole == "pal" || normRole == "replica") {
      // In CUSTOM_LLM_FULL mode, Tavus runs OpenRouter directly inside the PAL layer,
      // so we persist the replica's spoken transcript into Room history here.
      val session = _activeTavusSession.value
      if (session?.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL) {
        viewModelScope.launch {
          val convId = ensureActiveConversation()
          repository.addMessage(
            conversationId = convId,
            role = "assistant",
            content = clean,
            modelUsed = resolveChatModelId(settings.value),
          )
        }
      }
    }
  }

  fun onAvatarFps(fps: Int) {
    _avatarFps.value = fps
  }

  fun onAutoQualityReduced(quality: GraphicQualityMode) {
    if (!settings.value.autoReduceQuality) return
    viewModelScope.launch {
      settingsRepo.setGraphicQuality(quality)
    }
  }

  fun onGlbStatusChanged(loaded: Boolean, statusText: String) {
    _glbLoaded.value = loaded
    _glbStatusMessage.value = statusText
  }

  fun onAvatarError(message: String) {
    reportError(message)
  }

  fun onAvatarStateAcknowledged(state: AssistantState) {
    // Confirmed by Avatar Stage
  }

  fun clearError() {
    _errorMessage.value = null
    if (_assistantState.value == AssistantState.ERROR) {
      setAssistantState(AssistantState.IDLE)
    }
    if (_tavusSessionStatus.value == TavusSessionStatus.ERROR) {
      _tavusSessionStatus.value = TavusSessionStatus.IDLE
    }
  }

  // --- Tavus Replica Validation & Session Lifecycle (Explicit User Consent Only) ---

  fun validateTavusReplica() {
    viewModelScope.launch {
      _isTestingTavus.value = true
      val s = settings.value
      val tavusKey = settingsRepo.getTavusApiKeyFromBuildConfig()
      val res = tavusClient.testConnection(
        tavusApiKey = tavusKey,
        replicaId = s.tavusReplicaId,
        backendBaseUrl = s.tavusBackendUrl,
      )
      _tavusConnectionResult.value = res
      if (res.success) {
        tavusClient.validateReplica(tavusKey, s.tavusReplicaId, s.tavusBackendUrl)
          .onSuccess { _validatedReplica.value = it }
      } else {
        _validatedReplica.value = null
      }
      _isTestingTavus.value = false
    }
  }

  fun startTavusSession() {
    if (_activeTavusSession.value != null ||
      _tavusSessionStatus.value == TavusSessionStatus.VALIDATING_REPLICA ||
      _tavusSessionStatus.value == TavusSessionStatus.CREATING_SESSION ||
      _tavusSessionStatus.value == TavusSessionStatus.CONNECTING_WEBRTC
    ) {
      return
    }

    viewModelScope.launch {
      _errorMessage.value = null
      _tavusSessionStatus.value = TavusSessionStatus.VALIDATING_REPLICA

      val s = settings.value
      val tavusKey = settingsRepo.getTavusApiKeyFromBuildConfig()
      val replicaValidation = tavusClient.validateReplica(
        tavusApiKey = tavusKey,
        replicaId = s.tavusReplicaId,
        backendBaseUrl = s.tavusBackendUrl,
      )

      val replicaInfo = replicaValidation.getOrElse { err ->
        _validatedReplica.value = null
        _tavusSessionStatus.value = TavusSessionStatus.ERROR
        reportError(
          err.localizedMessage
            ?: "Réplica Tavus '${s.tavusReplicaId}' indisponível. Nenhuma substituição automática foi feita."
        )
        return@launch
      }

      if (!replicaInfo.isReady) {
        _validatedReplica.value = replicaInfo
        _tavusSessionStatus.value = TavusSessionStatus.ERROR
        reportError(
          "Réplica '${replicaInfo.replicaId}' (${replicaInfo.replicaName}) está com status '${replicaInfo.status}' e não pode iniciar conversa."
        )
        return@launch
      }
      _validatedReplica.value = replicaInfo

      val chatModel = resolveChatModelId(s)
      if (s.tavusBackendUrl.isBlank() && s.openRouterApiKey.isBlank()) {
        _tavusSessionStatus.value = TavusSessionStatus.ERROR
        reportError("Configure sua OPENROUTER_API_KEY antes de iniciar a sessão Tavus.")
        return@launch
      }

      _tavusSessionStatus.value = TavusSessionStatus.CREATING_SESSION
      val memoryFacts = if (s.memoryEnabled) repository.getRecentMemoryFacts(15) else emptyList()
      val systemPrompt = buildSystemPrompt(s.personality, memoryFacts)

      val startRes = tavusClient.startConversation(
        tavusApiKey = tavusKey,
        openRouterApiKey = s.openRouterApiKey,
        chatModelId = chatModel,
        replicaId = s.tavusReplicaId,
        personaName = s.personality.name,
        systemPrompt = systemPrompt,
        preferredMode = s.tavusPipelineMode,
        voiceId = s.tavusVoiceId,
        customGreeting = "Olá! Eu sou ${s.personality.name}. Como posso ajudar você hoje?",
        backendBaseUrl = s.tavusBackendUrl,
      )

      startRes.onSuccess { session ->
        _activeTavusSession.value = session
        _tavusSessionStatus.value = TavusSessionStatus.CONNECTING_WEBRTC
        _avatarCommands.tryEmit(
          AvatarJsCommand.JoinTavusRoom(
            conversationUrl = session.conversationUrl,
            conversationId = session.conversationId,
            pipelineMode = session.pipelineMode.apiValue,
          )
        )
      }.onFailure { err ->
        _tavusSessionStatus.value = TavusSessionStatus.ERROR
        reportError(err.localizedMessage ?: "Falha ao criar sessão CVI na Tavus.")
      }
    }
  }

  fun endTavusSession() {
    val session = _activeTavusSession.value
    _continuousStatus.value = ContinuousStatus.OFF
    voiceInput.stopListening()
    activeGenerationJob?.cancel()
    _avatarCommands.tryEmit(AvatarJsCommand.LeaveTavusRoom)

    if (session == null) {
      _tavusSessionStatus.value = TavusSessionStatus.IDLE
      setAssistantState(AssistantState.IDLE)
      return
    }

    viewModelScope.launch {
      _tavusSessionStatus.value = TavusSessionStatus.ENDING
      val s = settings.value
      val tavusKey = settingsRepo.getTavusApiKeyFromBuildConfig()
      tavusClient.endConversation(tavusKey, session.conversationId, s.tavusBackendUrl)
      _activeTavusSession.value = null
      _tavusSessionStatus.value = TavusSessionStatus.IDLE
      setAssistantState(AssistantState.IDLE)
    }
  }

  fun toggleWebRtcMic() {
    val next = !_webrtcMicMuted.value
    _webrtcMicMuted.value = next
    _avatarCommands.tryEmit(AvatarJsCommand.SetMicMuted(next))
  }

  // --- OpenRouter Catalog & Connection ---

  fun refreshModelCatalog() {
    viewModelScope.launch {
      _isLoadingModels.value = true
      val key = settings.value.openRouterApiKey
      val res = openRouter.fetchModelsCatalog(key.ifBlank { null })
      res.onSuccess { list ->
        _catalogModels.value = list
        if (settings.value.chatModelId.isBlank()) {
          val bestFree = openRouter.pickBestDefaultFreeChatModel(list)
          if (bestFree.isNotBlank()) {
            settingsRepo.setChatModel(bestFree)
          }
        }
      }.onFailure { err ->
        if (_catalogModels.value.isEmpty()) {
          _errorMessage.value = "Catálogo OpenRouter: ${err.localizedMessage ?: "erro ao carregar"}"
        }
      }
      _isLoadingModels.value = false
    }
  }

  fun testOpenRouterConnection(apiKeyOverride: String? = null) {
    viewModelScope.launch {
      _isTestingConnection.value = true
      val keyToTest = apiKeyOverride ?: settings.value.openRouterApiKey
      val res = openRouter.testConnection(keyToTest)
      _connectionTestResult.value = res
      _isTestingConnection.value = false
      if (res.success) {
        refreshModelCatalog()
      }
    }
  }

  // --- Chat & OpenRouter + Tavus Messaging ---

  fun sendUserMessage(rawText: String) {
    val text = rawText.trim()
    if (text.isBlank()) return
    _errorMessage.value = null
    consecutiveEmptyCount = 0

    interruptSpeech(resumeListening = false)

    val activeSession = _activeTavusSession.value
    if (activeSession != null &&
      _tavusSessionStatus.value == TavusSessionStatus.ACTIVE &&
      activeSession.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL
    ) {
      // Tavus PAL is configured with OpenRouter as custom LLM layer -> send via CVI conversation.respond
      viewModelScope.launch {
        val convId = ensureActiveConversation()
        saveUserMessageToDb(convId, text)
        setAssistantState(AssistantState.THINKING)
        _avatarCommands.tryEmit(AvatarJsCommand.SendTavusRespond(text))
      }
      return
    }

    // External OpenRouter Flow (with Tavus Echo audiovisual playback if session is active, or text chat)
    activeGenerationJob = viewModelScope.launch {
      val convId = ensureActiveConversation()
      val currentSettings = settings.value

      saveUserMessageToDb(convId, text)
      setAssistantState(AssistantState.THINKING)

      val modelId = resolveChatModelId(currentSettings)
      if (currentSettings.openRouterApiKey.isBlank()) {
        val msg = "Configure sua API Key da OpenRouter em Configurações para conversar com a IA."
        reportError(msg)
        repository.addMessage(convId, role = "assistant", content = msg, emotion = "sad")
        return@launch
      }
      if (modelId.isBlank()) {
        val msg = "Nenhum modelo gratuito disponível no catálogo ainda. Atualize os modelos em Configurações."
        reportError(msg)
        return@launch
      }

      val memoryFacts = if (currentSettings.memoryEnabled) {
        repository.getRecentMemoryFacts(15)
      } else {
        emptyList()
      }
      val systemPrompt = buildSystemPrompt(currentSettings.personality, memoryFacts)
      val historyPayload = repository.getMessagesSnapshot(convId)
        .takeLast(16)
        .map { ChatMessagePayload(role = it.role, content = it.content) }
      val fullPayload = listOf(ChatMessagePayload("system", systemPrompt)) + historyPayload

      val assistantMsgId = repository.addMessage(
        conversationId = convId,
        role = "assistant",
        content = "…",
        modelUsed = modelId,
      )

      val useTavusEcho = activeSession != null && _tavusSessionStatus.value == TavusSessionStatus.ACTIVE
      val streamedText = StringBuilder()
      val sentenceBuffer = StringBuilder()
      var lastDbUpdateMs = 0L
      val ttsJobs = mutableListOf<Job>()
      val ttsModelInfo = _catalogModels.value.firstOrNull { it.id == currentSettings.ttsModelId }

      openRouter.streamChatCompletion(
        apiKey = currentSettings.openRouterApiKey,
        modelId = modelId,
        messages = fullPayload,
      ).collect { event ->
        when (event) {
          is ChatStreamEvent.DeltaText -> {
            streamedText.append(event.text)
            sentenceBuffer.append(event.text)

            val now = System.currentTimeMillis()
            if (now - lastDbUpdateMs > 120L) {
              lastDbUpdateMs = now
              repository.updateMessage(assistantMsgId, streamedText.toString(), "neutral")
            }

            flushCompleteSentences(sentenceBuffer) { sentence ->
              if (useTavusEcho) {
                _avatarCommands.tryEmit(AvatarJsCommand.SendTavusEcho(sentence))
              } else {
                _avatarCommands.tryEmit(AvatarJsCommand.SetEmotion(inferEmotion(sentence)))
                val job = launch {
                  ttsPlayer.speakSentence(
                    text = sentence,
                    apiKey = currentSettings.openRouterApiKey,
                    ttsModelInfo = ttsModelInfo,
                    ttsModelId = currentSettings.ttsModelId,
                    voiceName = currentSettings.ttsVoiceName,
                    speechRate = currentSettings.speechRate,
                    volume = currentSettings.volume,
                  )
                }
                ttsJobs.add(job)
              }
            }
          }

          is ChatStreamEvent.Completed -> {
            val finalRaw = event.fullText.ifBlank { streamedText.toString() }
            val emotion = inferEmotion(finalRaw)
            repository.updateMessage(assistantMsgId, finalRaw, emotion.jsName)
            _avatarCommands.tryEmit(AvatarJsCommand.SetEmotion(emotion))

            val remaining = sentenceBuffer.toString().trim()
            if (useTavusEcho) {
              if (remaining.isNotEmpty()) {
                _avatarCommands.tryEmit(AvatarJsCommand.SendTavusEcho(remaining))
              }
            } else {
              if (remaining.isNotEmpty()) {
                val job = launch {
                  ttsPlayer.speakSentence(
                    text = remaining,
                    apiKey = currentSettings.openRouterApiKey,
                    ttsModelInfo = ttsModelInfo,
                    ttsModelId = currentSettings.ttsModelId,
                    voiceName = currentSettings.ttsVoiceName,
                    speechRate = currentSettings.speechRate,
                    volume = currentSettings.volume,
                  )
                }
                ttsJobs.add(job)
              }
              ttsJobs.forEach { it.join() }
              ttsPlayer.finishSequence()
              _avatarCommands.tryEmit(AvatarJsCommand.SetVisemes(VisemeWeights(sil = 1f)))
              if (_continuousStatus.value == ContinuousStatus.ACTIVE) {
                setAssistantState(AssistantState.IDLE)
                delay(180L)
                if (_continuousStatus.value == ContinuousStatus.ACTIVE) {
                  startListeningOnce()
                }
              } else {
                setAssistantState(AssistantState.IDLE)
              }
            }
          }

          is ChatStreamEvent.Error -> {
            repository.updateMessage(assistantMsgId, "Erro: ${event.message}", "sad")
            _avatarCommands.tryEmit(AvatarJsCommand.SetEmotion(AvatarEmotion.SAD))
            reportError(event.message)
          }
        }
      }
    }
  }

  private suspend fun saveUserMessageToDb(convId: Long, text: String) {
    lastSavedUserText = text
    lastSavedUserTimestamp = System.currentTimeMillis()
    val existingMsgs = repository.getMessagesSnapshot(convId)
    if (existingMsgs.isEmpty()) {
      val autoTitle = text.take(40).let { if (text.length > 40) "$it…" else it }
      repository.updateConversationTitle(convId, autoTitle)
    }
    repository.addMessage(convId, role = "user", content = text)
    if (settings.value.memoryEnabled) {
      extractAndSaveMemory(text)
    }
  }

  private fun flushCompleteSentences(
    buffer: StringBuilder,
    onSentenceReady: (String) -> Unit,
  ) {
    while (true) {
      val str = buffer.toString()
      val endIdx = str.indexOfFirst { it == '.' || it == '!' || it == '?' || it == '\n' }
      if (endIdx < 0) break
      if (endIdx < 14 && str[endIdx] != '\n') {
        val nextIdx = str.indexOfAny(charArrayOf('.', '!', '?', '\n'), startIndex = endIdx + 1)
        if (nextIdx < 0) break
        val piece = str.substring(0, nextIdx + 1).trim()
        buffer.delete(0, nextIdx + 1)
        if (piece.isNotBlank()) onSentenceReady(piece)
      } else {
        val piece = str.substring(0, endIdx + 1).trim()
        buffer.delete(0, endIdx + 1)
        if (piece.isNotBlank()) onSentenceReady(piece)
      }
    }
  }

  // --- Voice Input & Continuous Conversation ---

  fun startListeningOnce() {
    val session = _activeTavusSession.value
    if (session != null &&
      _tavusSessionStatus.value == TavusSessionStatus.ACTIVE &&
      session.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL
    ) {
      // WebRTC microphone handles voice directly in Tavus Full mode
      if (_webrtcMicMuted.value) {
        _webrtcMicMuted.value = false
        _avatarCommands.tryEmit(AvatarJsCommand.SetMicMuted(false))
      }
      if (_assistantState.value == AssistantState.SPEAKING) {
        interruptSpeech(resumeListening = true)
      } else {
        setAssistantState(AssistantState.LISTENING)
      }
      return
    }

    if (_assistantState.value == AssistantState.SPEAKING) {
      interruptSpeech(resumeListening = false)
    }
    _errorMessage.value = null
    voiceInput.setEchoMuted(false)
    setAssistantState(AssistantState.LISTENING)

    val s = settings.value
    val sttModelInfo = _catalogModels.value.firstOrNull { it.id == s.sttModelId }
    if (s.sttModelId != "native-pt-br" &&
      sttModelInfo != null &&
      sttModelInfo.supportsAudioInput &&
      s.openRouterApiKey.isNotBlank()
    ) {
      voiceInput.startOpenRouterAudioCapture(s.openRouterApiKey, s.sttModelId)
    } else {
      voiceInput.startNativePtBrListening()
    }
  }

  fun stopListening() {
    val session = _activeTavusSession.value
    if (session != null &&
      _tavusSessionStatus.value == TavusSessionStatus.ACTIVE &&
      session.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL
    ) {
      _webrtcMicMuted.value = true
      _avatarCommands.tryEmit(AvatarJsCommand.SetMicMuted(true))
      if (_assistantState.value == AssistantState.LISTENING) {
        setAssistantState(AssistantState.IDLE)
      }
      return
    }

    voiceInput.stopListening()
    _partialTranscript.value = ""
    if (_assistantState.value == AssistantState.LISTENING) {
      setAssistantState(AssistantState.IDLE)
    }
  }

  private fun handleVoiceTranscript(transcript: String) {
    if (transcript.isBlank()) {
      consecutiveEmptyCount++
      if (_continuousStatus.value == ContinuousStatus.ACTIVE && consecutiveEmptyCount < 3) {
        viewModelScope.launch {
          delay(250L)
          if (_continuousStatus.value == ContinuousStatus.ACTIVE) {
            startListeningOnce()
          }
        }
      } else {
        if (_continuousStatus.value == ContinuousStatus.ACTIVE) {
          _continuousStatus.value = ContinuousStatus.PAUSED
        }
        setAssistantState(AssistantState.IDLE)
      }
      return
    }
    consecutiveEmptyCount = 0
    sendUserMessage(transcript)
  }

  fun startContinuousConversation() {
    _continuousStatus.value = ContinuousStatus.ACTIVE
    consecutiveEmptyCount = 0
    if (_activeTavusSession.value != null &&
      _activeTavusSession.value?.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL
    ) {
      _webrtcMicMuted.value = false
      _avatarCommands.tryEmit(AvatarJsCommand.SetMicMuted(false))
      setAssistantState(AssistantState.LISTENING)
    } else if (_assistantState.value == AssistantState.IDLE || _assistantState.value == AssistantState.ERROR) {
      startListeningOnce()
    }
  }

  fun pauseContinuousConversation() {
    _continuousStatus.value = ContinuousStatus.PAUSED
    voiceInput.stopListening()
    if (_activeTavusSession.value != null &&
      _activeTavusSession.value?.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL
    ) {
      _webrtcMicMuted.value = true
      _avatarCommands.tryEmit(AvatarJsCommand.SetMicMuted(true))
    }
    if (_assistantState.value == AssistantState.LISTENING) {
      setAssistantState(AssistantState.IDLE)
    }
  }

  fun stopContinuousConversation() {
    _continuousStatus.value = ContinuousStatus.OFF
    voiceInput.stopListening()
    interruptSpeech(resumeListening = false)
    setAssistantState(AssistantState.IDLE)
  }

  fun interruptSpeech(resumeListening: Boolean = true) {
    activeGenerationJob?.cancel()
    activeGenerationJob = null
    ttsPlayer.interrupt()
    voiceInput.setEchoMuted(false)
    if (_activeTavusSession.value != null) {
      _avatarCommands.tryEmit(AvatarJsCommand.SendTavusInterrupt)
    }
    setAssistantState(AssistantState.IDLE)
    if (resumeListening && _continuousStatus.value == ContinuousStatus.ACTIVE) {
      viewModelScope.launch {
        delay(200L)
        if (_continuousStatus.value == ContinuousStatus.ACTIVE) {
          startListeningOnce()
        }
      }
    }
  }

  fun replayMessage(text: String) {
    if (text.isBlank()) return
    interruptSpeech(resumeListening = false)
    if (_activeTavusSession.value != null && _tavusSessionStatus.value == TavusSessionStatus.ACTIVE) {
      _avatarCommands.tryEmit(AvatarJsCommand.SendTavusEcho(text))
      return
    }
    val s = settings.value
    val ttsModelInfo = _catalogModels.value.firstOrNull { it.id == s.ttsModelId }
    viewModelScope.launch {
      try {
        ttsPlayer.speakSentence(
          text = text,
          apiKey = s.openRouterApiKey,
          ttsModelInfo = ttsModelInfo,
          ttsModelId = s.ttsModelId,
          voiceName = s.ttsVoiceName,
          speechRate = s.speechRate,
          volume = s.volume,
        )
      } finally {
        ttsPlayer.finishSequence()
        setAssistantState(AssistantState.IDLE)
      }
    }
  }

  // --- Conversations & Memory CRUD ---

  fun createNewConversation() {
    viewModelScope.launch {
      interruptSpeech(resumeListening = false)
      val id = repository.createConversation("Nova conversa")
      _activeConversationId.value = id
      settingsRepo.setActiveConversationId(id)
    }
  }

  fun selectConversation(id: Long) {
    viewModelScope.launch {
      interruptSpeech(resumeListening = false)
      _activeConversationId.value = id
      settingsRepo.setActiveConversationId(id)
    }
  }

  fun deleteConversation(id: Long) {
    viewModelScope.launch {
      repository.deleteConversation(id)
      if (_activeConversationId.value == id) {
        val remaining = repository.conversations.first()
        val nextId = if (remaining.isNotEmpty()) {
          remaining.first().id
        } else {
          repository.createConversation("Conversa com ${settings.value.personality.name}")
        }
        _activeConversationId.value = nextId
        settingsRepo.setActiveConversationId(nextId)
      }
    }
  }

  fun deleteMemoryFact(id: Long) {
    viewModelScope.launch {
      repository.deleteMemoryFact(id)
    }
  }

  fun addManualMemoryFact(fact: String) {
    viewModelScope.launch {
      repository.addMemoryFact(fact, "usuário")
    }
  }

  fun wipeAllLocalData() {
    viewModelScope.launch {
      endTavusSession()
      stopContinuousConversation()
      repository.wipeAllData()
      settingsRepo.clearAllSettings()
      val newId = repository.createConversation("Conversa com Clara")
      _activeConversationId.value = newId
      settingsRepo.setActiveConversationId(newId)
      _connectionTestResult.value = null
      _tavusConnectionResult.value = null
      _validatedReplica.value = null
      refreshModelCatalog()
    }
  }

  // --- Settings Updates ---

  fun saveApiKey(key: String) = viewModelScope.launch {
    settingsRepo.saveApiKey(key)
    _connectionTestResult.value = null
  }

  fun setTavusBackendUrl(url: String) = viewModelScope.launch {
    settingsRepo.setTavusBackendUrl(url)
    _tavusConnectionResult.value = null
  }

  fun setTavusReplicaId(replicaId: String) = viewModelScope.launch {
    settingsRepo.setTavusReplicaId(replicaId)
    _tavusConnectionResult.value = null
    _validatedReplica.value = null
  }

  fun setTavusPipelineMode(mode: TavusPipelineMode) = viewModelScope.launch {
    settingsRepo.setTavusPipelineMode(mode)
  }

  fun setTavusVoiceId(voiceId: String) = viewModelScope.launch {
    settingsRepo.setTavusVoiceId(voiceId)
  }

  fun setVideoFitMode(mode: TavusVideoFitMode) {
    _avatarCommands.tryEmit(AvatarJsCommand.SetVideoFit(mode))
    viewModelScope.launch {
      settingsRepo.setVideoFitMode(mode)
    }
  }

  fun setAvatarMode(mode: AvatarEngineMode) {
    if (mode == AvatarEngineMode.AVATAR_2D_ANIME && _activeTavusSession.value != null) {
      endTavusSession()
    }
    _glbLoaded.value = false
    _glbStatusMessage.value = ""
    _avatarCommands.tryEmit(AvatarJsCommand.SetAvatarMode(mode))
    val glbUrl = settings.value.glbModelUrl
    if (mode == AvatarEngineMode.AVATAR_3D_REALISTIC && glbUrl.isNotBlank()) {
      _avatarCommands.tryEmit(AvatarJsCommand.LoadGlbModel(glbUrl))
    }
    viewModelScope.launch {
      settingsRepo.setAvatarMode(mode)
    }
  }

  fun setGlbModelUrl(url: String) {
    val clean = url.trim()
    viewModelScope.launch {
      settingsRepo.setGlbModelUrl(clean)
    }
    if (settings.value.avatarMode == AvatarEngineMode.AVATAR_3D_REALISTIC) {
      _avatarCommands.tryEmit(AvatarJsCommand.LoadGlbModel(clean))
    }
  }

  fun setGraphicQuality(quality: GraphicQualityMode) {
    _avatarCommands.tryEmit(AvatarJsCommand.SetQuality(quality))
    viewModelScope.launch {
      settingsRepo.setGraphicQuality(quality)
    }
  }

  fun setAutoReduceQuality(enabled: Boolean) = viewModelScope.launch {
    settingsRepo.setAutoReduceQuality(enabled)
  }

  fun setChatModel(modelId: String) = viewModelScope.launch {
    settingsRepo.setChatModel(modelId)
  }

  fun setSttModel(modelId: String) = viewModelScope.launch {
    settingsRepo.setSttModel(modelId)
  }

  fun setTtsModel(modelId: String) = viewModelScope.launch {
    settingsRepo.setTtsModel(modelId)
  }

  fun setTtsVoice(voiceName: String) = viewModelScope.launch {
    settingsRepo.setTtsVoiceName(voiceName)
  }

  fun setSpeechRate(rate: Float) = viewModelScope.launch {
    settingsRepo.setSpeechRate(rate)
  }

  fun setVolume(volume: Float) {
    ttsPlayer.setVolume(volume)
    _avatarCommands.tryEmit(AvatarJsCommand.SetVolume(volume))
    viewModelScope.launch {
      settingsRepo.setVolume(volume)
    }
  }

  fun setMemoryEnabled(enabled: Boolean) = viewModelScope.launch {
    settingsRepo.setMemoryEnabled(enabled)
  }

  fun savePersonality(personality: AssistantPersonality) = viewModelScope.launch {
    settingsRepo.savePersonality(personality)
  }

  // --- Helpers ---

  private suspend fun ensureActiveConversation(): Long {
    val cur = _activeConversationId.value
    if (cur != null) return cur
    val id = repository.createConversation("Conversa com ${settings.value.personality.name}")
    _activeConversationId.value = id
    settingsRepo.setActiveConversationId(id)
    return id
  }

  private fun resolveChatModelId(s: AppSettings): String {
    if (s.chatModelId.isNotBlank()) return s.chatModelId
    return openRouter.pickBestDefaultFreeChatModel(_catalogModels.value)
  }

  private fun buildSystemPrompt(
    p: AssistantPersonality,
    memories: List<MemoryFactEntity>,
  ): String = buildString {
    appendLine("Você é ${p.name}, uma assistente virtual humana fotorrealista conversando em tempo real em português brasileiro (pt-BR).")
    appendLine("Personalidade: ${p.traits}.")
    appendLine("Comportamento: ${p.behavior}.")
    appendLine("Estilo de comunicação: ${p.communicationStyle}.")
    if (p.customInstructions.isNotBlank()) {
      appendLine("Instruções adicionais: ${p.customInstructions}")
    }
    if (memories.isNotEmpty()) {
      appendLine("\nMemória contextual lembrada sobre o usuário:")
      memories.forEach { appendLine("- ${it.fact}") }
    }
    appendLine("\nResponda sempre com naturalidade humana, pronúncia brasileira clara e frases adequadas para fala em voz alta (sem markdown pesado ou asteriscos).")
  }

  private suspend fun extractAndSaveMemory(userText: String) {
    val lower = userText.lowercase()
    val triggers = listOf(
      "meu nome é", "me chamo", "pode me chamar de",
      "eu gosto de", "adoro ", "prefiro ",
      "eu trabalho com", "sou ", "moro em", "lembre que", "lembra que",
    )
    if (triggers.any { lower.contains(it) } && userText.length in 8..180) {
      repository.addMemoryFact(userText.trim(), category = "contexto")
    }
  }

  private fun inferEmotion(text: String): AvatarEmotion {
    val lower = text.lowercase()
    return when {
      listOf("desculpe", "sinto muito", "triste", "pena", "erro", "lamento").any { lower.contains(it) } ->
        AvatarEmotion.SAD
      listOf("uau", "incrível", "surpresa", "nossa", "caramba", "?!").any { lower.contains(it) } ->
        AvatarEmotion.SURPRISED
      listOf("feliz", "ótimo", "maravilha", "alegria", "adorei", "parabéns", "claro!", "com certeza").any { lower.contains(it) } ->
        AvatarEmotion.HAPPY
      listOf("analisando", "pensando", "interessante", "vejamos", "talvez", "considerando").any { lower.contains(it) } ->
        AvatarEmotion.THOUGHTFUL
      else -> AvatarEmotion.NEUTRAL
    }
  }

  private fun setAssistantState(state: AssistantState) {
    _assistantState.value = state
    _avatarCommands.tryEmit(AvatarJsCommand.SetState(state))
  }

  private fun reportError(msg: String) {
    _errorMessage.value = msg
    setAssistantState(AssistantState.ERROR)
  }

  override fun onCleared() {
    super.onCleared()
    voiceInput.stopListening()
    ttsPlayer.release()
    val session = _activeTavusSession.value
    if (session != null) {
      val s = settings.value
      val tavusKey = settingsRepo.getTavusApiKeyFromBuildConfig()
      // Best-effort cleanup of active Tavus CVI minutes
      kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
        tavusClient.endConversation(tavusKey, session.conversationId, s.tavusBackendUrl)
      }
    }
  }
}
