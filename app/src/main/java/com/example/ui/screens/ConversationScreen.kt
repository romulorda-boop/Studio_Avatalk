package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.MessageEntity
import com.example.domain.model.AssistantState
import com.example.domain.model.AvatarEngineMode
import com.example.domain.model.ContinuousStatus
import com.example.domain.model.GraphicQualityMode
import com.example.domain.model.TavusPipelineMode
import com.example.domain.model.TavusReplicaInfo
import com.example.domain.model.TavusSessionStatus
import com.example.domain.model.TavusVideoFitMode
import com.example.ui.AuraViewModel
import com.example.ui.components.AvatarWebView
import com.example.ui.theme.AuraAmber
import com.example.ui.theme.AuraEmerald
import com.example.ui.theme.AuraRose
import com.example.ui.theme.AuraViolet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConversationScreen(
  viewModel: AuraViewModel,
  onOpenSettings: () -> Unit,
  onOpenHistory: () -> Unit,
) {
  val context = LocalContext.current
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val messages by viewModel.messages.collectAsStateWithLifecycle()
  val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
  val continuousStatus by viewModel.continuousStatus.collectAsStateWithLifecycle()
  val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
  val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
  val micLevel by viewModel.micLevel.collectAsStateWithLifecycle()
  val avatarFps by viewModel.avatarFps.collectAsStateWithLifecycle()
  val avatarReady by viewModel.avatarReady.collectAsStateWithLifecycle()
  val tavusSessionStatus by viewModel.tavusSessionStatus.collectAsStateWithLifecycle()
  val activeTavusSession by viewModel.activeTavusSession.collectAsStateWithLifecycle()
  val validatedReplica by viewModel.validatedReplica.collectAsStateWithLifecycle()
  val isTestingTavus by viewModel.isTestingTavus.collectAsStateWithLifecycle()
  val tavusConnectionResult by viewModel.tavusConnectionResult.collectAsStateWithLifecycle()
  val tavusVideoResolution by viewModel.tavusVideoResolution.collectAsStateWithLifecycle()
  val webrtcMicMuted by viewModel.webrtcMicMuted.collectAsStateWithLifecycle()
  val glbLoaded by viewModel.glbLoaded.collectAsStateWithLifecycle()
  val glbStatusMessage by viewModel.glbStatusMessage.collectAsStateWithLifecycle()

  var textInput by rememberSaveable { mutableStateOf("") }
  var showVolumeBar by rememberSaveable { mutableStateOf(false) }
  var pendingVoiceAction by remember { mutableStateOf<(() -> Unit)?>(null) }

  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      pendingVoiceAction?.invoke()
    } else {
      viewModel.onAvatarError("Permissão de microfone negada. Ative nas configurações do Android para usar entrada de voz e WebRTC.")
    }
    pendingVoiceAction = null
  }

  fun runWithMicPermission(action: () -> Unit) {
    val hasPerm = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED
    if (hasPerm) {
      action()
    } else {
      pendingVoiceAction = action
      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  val keysMissing = if (settings.avatarMode == AvatarEngineMode.AVATAR_3D_REALISTIC) {
    (!settings.tavusApiKeyConfigured && settings.tavusBackendUrl.isBlank() && settings.glbModelUrl.isBlank()) ||
      (settings.openRouterApiKey.isBlank() && settings.tavusBackendUrl.isBlank())
  } else {
    settings.openRouterApiKey.isBlank() && settings.tavusBackendUrl.isBlank()
  }

  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val isWideLayout = maxWidth >= 680.dp

      if (isWideLayout) {
        Row(modifier = Modifier.fillMaxSize()) {
          AvatarStagePane(
            viewModel = viewModel,
            personaName = settings.personality.name,
            avatarMode = settings.avatarMode,
            graphicQuality = settings.graphicQuality,
            replicaId = settings.tavusReplicaId,
            glbModelUrl = settings.glbModelUrl,
            glbLoaded = glbLoaded,
            glbStatusMessage = glbStatusMessage,
            assistantState = assistantState,
            avatarReady = avatarReady,
            avatarFps = avatarFps,
            tavusSessionStatus = tavusSessionStatus,
            activePipelineMode = activeTavusSession?.pipelineMode,
            validatedReplica = validatedReplica,
            isTestingTavus = isTestingTavus,
            tavusValidationMessage = tavusConnectionResult?.message,
            tavusValidationSuccess = tavusConnectionResult?.success,
            tavusVideoResolution = tavusVideoResolution,
            videoFitMode = settings.videoFitMode,
            micLevel = micLevel,
            showVolumeBar = showVolumeBar,
            volume = settings.volume,
            onToggleVolumeBar = { showVolumeBar = !showVolumeBar },
            onVolumeChange = viewModel::setVolume,
            onToggleAvatarMode = {
              val next = if (settings.avatarMode == AvatarEngineMode.AVATAR_2D_ANIME) {
                AvatarEngineMode.AVATAR_3D_REALISTIC
              } else {
                AvatarEngineMode.AVATAR_2D_ANIME
              }
              viewModel.setAvatarMode(next)
            },
            onToggleVideoFit = {
              val next = if (settings.videoFitMode == TavusVideoFitMode.CONTAIN) {
                TavusVideoFitMode.COVER
              } else {
                TavusVideoFitMode.CONTAIN
              }
              viewModel.setVideoFitMode(next)
            },
            onStartTavusSession = { runWithMicPermission { viewModel.startTavusSession() } },
            onEndTavusSession = viewModel::endTavusSession,
            onValidateReplica = viewModel::validateTavusReplica,
            onOpenHistory = onOpenHistory,
            onOpenSettings = onOpenSettings,
            modifier = Modifier
              .weight(0.52f)
              .fillMaxHeight(),
          )
          ChatAndVoicePane(
            messages = messages,
            assistantState = assistantState,
            continuousStatus = continuousStatus,
            avatarMode = settings.avatarMode,
            tavusActive = tavusSessionStatus == TavusSessionStatus.ACTIVE,
            isFullWebRtcMode = activeTavusSession?.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL,
            webrtcMicMuted = webrtcMicMuted,
            partialTranscript = partialTranscript,
            errorMessage = errorMessage,
            keysMissing = keysMissing,
            activeModelId = settings.chatModelId,
            textInput = textInput,
            onTextInputChange = { textInput = it },
            onSendText = {
              val msg = textInput
              textInput = ""
              viewModel.sendUserMessage(msg)
            },
            onMicClick = {
              val session = activeTavusSession
              if (session != null && session.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL) {
                viewModel.toggleWebRtcMic()
              } else if (assistantState == AssistantState.LISTENING) {
                viewModel.stopListening()
              } else {
                runWithMicPermission { viewModel.startListeningOnce() }
              }
            },
            onContinuousStartOrResume = {
              runWithMicPermission { viewModel.startContinuousConversation() }
            },
            onContinuousPause = viewModel::pauseContinuousConversation,
            onContinuousStop = viewModel::stopContinuousConversation,
            onInterruptSpeech = { viewModel.interruptSpeech(resumeListening = true) },
            onReplayMessage = viewModel::replayMessage,
            onDismissError = viewModel::clearError,
            onOpenSettings = onOpenSettings,
            modifier = Modifier
              .weight(0.48f)
              .fillMaxHeight(),
          )
        }
      } else {
        Column(modifier = Modifier.fillMaxSize()) {
          AvatarStagePane(
            viewModel = viewModel,
            personaName = settings.personality.name,
            avatarMode = settings.avatarMode,
            graphicQuality = settings.graphicQuality,
            replicaId = settings.tavusReplicaId,
            glbModelUrl = settings.glbModelUrl,
            glbLoaded = glbLoaded,
            glbStatusMessage = glbStatusMessage,
            assistantState = assistantState,
            avatarReady = avatarReady,
            avatarFps = avatarFps,
            tavusSessionStatus = tavusSessionStatus,
            activePipelineMode = activeTavusSession?.pipelineMode,
            validatedReplica = validatedReplica,
            isTestingTavus = isTestingTavus,
            tavusValidationMessage = tavusConnectionResult?.message,
            tavusValidationSuccess = tavusConnectionResult?.success,
            tavusVideoResolution = tavusVideoResolution,
            videoFitMode = settings.videoFitMode,
            micLevel = micLevel,
            showVolumeBar = showVolumeBar,
            volume = settings.volume,
            onToggleVolumeBar = { showVolumeBar = !showVolumeBar },
            onVolumeChange = viewModel::setVolume,
            onToggleAvatarMode = {
              val next = if (settings.avatarMode == AvatarEngineMode.AVATAR_2D_ANIME) {
                AvatarEngineMode.AVATAR_3D_REALISTIC
              } else {
                AvatarEngineMode.AVATAR_2D_ANIME
              }
              viewModel.setAvatarMode(next)
            },
            onToggleVideoFit = {
              val next = if (settings.videoFitMode == TavusVideoFitMode.CONTAIN) {
                TavusVideoFitMode.COVER
              } else {
                TavusVideoFitMode.CONTAIN
              }
              viewModel.setVideoFitMode(next)
            },
            onStartTavusSession = { runWithMicPermission { viewModel.startTavusSession() } },
            onEndTavusSession = viewModel::endTavusSession,
            onValidateReplica = viewModel::validateTavusReplica,
            onOpenHistory = onOpenHistory,
            onOpenSettings = onOpenSettings,
            modifier = Modifier
              .fillMaxWidth()
              .weight(0.49f),
          )
          ChatAndVoicePane(
            messages = messages,
            assistantState = assistantState,
            continuousStatus = continuousStatus,
            avatarMode = settings.avatarMode,
            tavusActive = tavusSessionStatus == TavusSessionStatus.ACTIVE,
            isFullWebRtcMode = activeTavusSession?.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL,
            webrtcMicMuted = webrtcMicMuted,
            partialTranscript = partialTranscript,
            errorMessage = errorMessage,
            keysMissing = keysMissing,
            activeModelId = settings.chatModelId,
            textInput = textInput,
            onTextInputChange = { textInput = it },
            onSendText = {
              val msg = textInput
              textInput = ""
              viewModel.sendUserMessage(msg)
            },
            onMicClick = {
              val session = activeTavusSession
              if (session != null && session.pipelineMode == TavusPipelineMode.CUSTOM_LLM_FULL) {
                viewModel.toggleWebRtcMic()
              } else if (assistantState == AssistantState.LISTENING) {
                viewModel.stopListening()
              } else {
                runWithMicPermission { viewModel.startListeningOnce() }
              }
            },
            onContinuousStartOrResume = {
              runWithMicPermission { viewModel.startContinuousConversation() }
            },
            onContinuousPause = viewModel::pauseContinuousConversation,
            onContinuousStop = viewModel::stopContinuousConversation,
            onInterruptSpeech = { viewModel.interruptSpeech(resumeListening = true) },
            onReplayMessage = viewModel::replayMessage,
            onDismissError = viewModel::clearError,
            onOpenSettings = onOpenSettings,
            modifier = Modifier
              .fillMaxWidth()
              .weight(0.51f),
          )
        }
      }
    }
  }
}

@Composable
private fun AvatarStagePane(
  viewModel: AuraViewModel,
  personaName: String,
  avatarMode: AvatarEngineMode,
  graphicQuality: GraphicQualityMode,
  replicaId: String,
  glbModelUrl: String,
  glbLoaded: Boolean,
  glbStatusMessage: String,
  assistantState: AssistantState,
  avatarReady: Boolean,
  avatarFps: Int,
  tavusSessionStatus: TavusSessionStatus,
  activePipelineMode: TavusPipelineMode?,
  validatedReplica: TavusReplicaInfo?,
  isTestingTavus: Boolean,
  tavusValidationMessage: String?,
  tavusValidationSuccess: Boolean?,
  tavusVideoResolution: String,
  videoFitMode: TavusVideoFitMode,
  micLevel: Float,
  showVolumeBar: Boolean,
  volume: Float,
  onToggleVolumeBar: () -> Unit,
  onVolumeChange: (Float) -> Unit,
  onToggleAvatarMode: () -> Unit,
  onToggleVideoFit: () -> Unit,
  onStartTavusSession: () -> Unit,
  onEndTavusSession: () -> Unit,
  onValidateReplica: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val stateColor by animateColorAsState(
    targetValue = when (assistantState) {
      AssistantState.IDLE -> MaterialTheme.colorScheme.primary
      AssistantState.LISTENING -> AuraEmerald
      AssistantState.THINKING -> AuraAmber
      AssistantState.SPEAKING -> AuraViolet
      AssistantState.ERROR -> AuraRose
    },
    label = "stateColor",
  )

  val pulse = rememberInfiniteTransition(label = "pulse")
  val pulseAlpha by pulse.animateFloat(
    initialValue = 0.45f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(750),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "pulseAlpha",
  )

  Box(modifier = modifier) {
    AvatarWebView(
      commands = viewModel.avatarCommands,
      isReady = avatarReady,
      onAvatarReady = viewModel::onAvatarReady,
      onFpsUpdate = viewModel::onAvatarFps,
      onAutoQualityReduced = viewModel::onAutoQualityReduced,
      onGlbStatusChanged = viewModel::onGlbStatusChanged,
      onSessionJoined = viewModel::onSessionJoined,
      onSessionLeft = viewModel::onSessionLeft,
      onReplicaTrackReady = viewModel::onReplicaTrackReady,
      onTavusSpeakingChanged = viewModel::onTavusSpeakingChanged,
      onTavusUtterance = viewModel::onTavusUtterance,
      onError = viewModel::onAvatarError,
      onStateAcknowledged = viewModel::onAvatarStateAcknowledged,
      modifier = Modifier.fillMaxSize(),
    )

    // No modo 3D Realista, exibe o guia visual + cartão Tavus / GLB quando nenhuma sessão 3D ativa está rodando
    if (avatarMode == AvatarEngineMode.AVATAR_3D_REALISTIC &&
      tavusSessionStatus != TavusSessionStatus.ACTIVE &&
      !glbLoaded
    ) {
      val isBusy = tavusSessionStatus == TavusSessionStatus.VALIDATING_REPLICA ||
        tavusSessionStatus == TavusSessionStatus.CREATING_SESSION ||
        tavusSessionStatus == TavusSessionStatus.CONNECTING_WEBRTC ||
        tavusSessionStatus == TavusSessionStatus.ENDING

      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 6.dp,
        modifier = Modifier
          .align(Alignment.Center)
          .padding(horizontal = 20.dp, vertical = 52.dp)
          .widthIn(max = 370.dp),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Image(
              painter = painterResource(id = R.drawable.img_clara_3d),
              contentDescription = "Guia visual 3D de $personaName",
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Modo 3D Realista • $replicaId",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = validatedReplica?.let {
                  "Réplica verificada: ${it.replicaName} (${it.status})."
                } ?: if (glbModelUrl.isNotBlank()) {
                  glbStatusMessage.ifBlank { "Preparado para GLB ou Tavus CVI." }
                } else {
                  "Inicie Tavus CVI (minutos gratuitos limitados) ou informe uma URL .glb rigada nas Configurações."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
              )
            }
          }

          if (!tavusValidationMessage.isNullOrBlank()) {
            Text(
              text = tavusValidationMessage,
              style = MaterialTheme.typography.labelSmall,
              color = if (tavusValidationSuccess == true) AuraEmerald else AuraRose,
              textAlign = TextAlign.Center,
            )
          }

          if (isBusy) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              Text(
                text = tavusSessionStatus.labelPt,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = onValidateReplica,
                enabled = !isTestingTavus,
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("validate_replica_button"),
              ) {
                if (isTestingTavus) {
                  CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                  Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text("Verificar", maxLines = 1)
              }

              Button(
                onClick = onStartTavusSession,
                modifier = Modifier
                  .weight(1.3f)
                  .minimumInteractiveComponentSize()
                  .testTag("start_tavus_session_button"),
              ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Iniciar Sessão", maxLines = 1)
              }
            }
          }
        }
      }
    }

    // Subtle bottom gradient blend into chat sheet
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(44.dp)
        .align(Alignment.BottomCenter)
        .background(
          Brush.verticalGradient(
            listOf(Color.Transparent, MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
          ),
        ),
    )

    // Top Studio HUD
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
        tonalElevation = 4.dp,
        modifier = Modifier.border(
          width = 1.dp,
          color = stateColor.copy(alpha = 0.45f),
          shape = RoundedCornerShape(24.dp),
        ),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier = Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(
                stateColor.copy(
                  alpha = if (assistantState == AssistantState.IDLE) 0.9f else pulseAlpha,
                ),
              ),
          )
          Column {
            Text(
              text = personaName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = assistantState.labelPt,
                style = MaterialTheme.typography.labelSmall,
                color = stateColor,
              )
              if (avatarFps > 0 && tavusSessionStatus == TavusSessionStatus.ACTIVE) {
                Text(
                  text = "• ${avatarFps}fps",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilledTonalIconButton(
          onClick = onToggleVolumeBar,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("volume_toggle_button"),
          colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
          ),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = "Controle de volume",
            tint = if (showVolumeBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
          )
        }
        FilledTonalIconButton(
          onClick = onOpenHistory,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("history_button"),
          colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
          ),
        ) {
          Icon(
            imageVector = Icons.Filled.History,
            contentDescription = stringResource(R.string.cd_history),
          )
        }
        FilledTonalIconButton(
          onClick = onOpenSettings,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("settings_button"),
          colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
          ),
        ) {
          Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = stringResource(R.string.cd_settings),
          )
        }
      }
    }

    // Floating Volume slider card
    AnimatedVisibility(
      visible = showVolumeBar,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .statusBarsPadding()
        .padding(top = 64.dp, end = 14.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
        tonalElevation = 8.dp,
        modifier = Modifier.width(220.dp),
      ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Volume da voz", style = MaterialTheme.typography.labelLarge)
            Text(
              text = "${(volume * 100).toInt()}%",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Slider(
            value = volume,
            onValueChange = onVolumeChange,
            modifier = Modifier.testTag("volume_slider"),
          )
        }
      }
    }

    if (assistantState == AssistantState.LISTENING) {
      LinearProgressIndicator(
        progress = { micLevel.coerceIn(0.15f, 1f) },
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .height(3.dp),
        color = AuraEmerald,
        trackColor = Color.Transparent,
      )
    }

    // Bottom-left Avatar mode switcher + telemetry pill
    Surface(
      onClick = onToggleAvatarMode,
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(start = 12.dp, bottom = 10.dp)
        .testTag("toggle_avatar_mode_pill"),
    ) {
      val modeBadge = if (avatarMode == AvatarEngineMode.AVATAR_2D_ANIME) {
        "2D Anime"
      } else if (tavusSessionStatus == TavusSessionStatus.ACTIVE) {
        "3D Tavus"
      } else if (glbLoaded) {
        "3D GLB"
      } else {
        "3D Realista"
      }
      val fpsSuffix = if (avatarFps > 0) " • ${avatarFps}fps" else ""
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = if (avatarMode == AvatarEngineMode.AVATAR_2D_ANIME) Icons.Filled.Face else Icons.Filled.Videocam,
          contentDescription = "Alternar entre Avatar 2D e 3D",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(15.dp),
        )
        Text(
          text = "$modeBadge • ${graphicQuality.labelPt}$fpsSuffix",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    // Bottom-right Active Session Controls (Widest Fit Toggle + End Session)
    if (tavusSessionStatus == TavusSessionStatus.ACTIVE) {
      Row(
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilledTonalIconButton(
          onClick = onToggleVideoFit,
          modifier = Modifier
            .size(38.dp)
            .minimumInteractiveComponentSize()
            .testTag("video_fit_toggle_button"),
          colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
          ),
        ) {
          Icon(
            imageVector = Icons.Filled.AspectRatio,
            contentDescription = if (videoFitMode == TavusVideoFitMode.CONTAIN) {
              "Alternar para preencher palco"
            } else {
              "Alternar para enquadramento amplo"
            },
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }

        FilledTonalButton(
          onClick = onEndTavusSession,
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = AuraRose.copy(alpha = 0.22f),
            contentColor = AuraRose,
          ),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("end_tavus_session_button"),
        ) {
          Icon(Icons.Filled.CallEnd, contentDescription = "Encerrar sessão Tavus", modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Encerrar", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

@Composable
private fun ChatAndVoicePane(
  messages: List<MessageEntity>,
  assistantState: AssistantState,
  continuousStatus: ContinuousStatus,
  avatarMode: AvatarEngineMode,
  tavusActive: Boolean,
  isFullWebRtcMode: Boolean,
  webrtcMicMuted: Boolean,
  partialTranscript: String,
  errorMessage: String?,
  keysMissing: Boolean,
  activeModelId: String,
  textInput: String,
  onTextInputChange: (String) -> Unit,
  onSendText: () -> Unit,
  onMicClick: () -> Unit,
  onContinuousStartOrResume: () -> Unit,
  onContinuousPause: () -> Unit,
  onContinuousStop: () -> Unit,
  onInterruptSpeech: () -> Unit,
  onReplayMessage: (String) -> Unit,
  onDismissError: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  LaunchedEffect(messages.size, messages.lastOrNull()?.content) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Surface(
    modifier = modifier,
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    tonalElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .navigationBarsPadding()
        .imePadding(),
    ) {
      if (keysMissing) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          shape = RoundedCornerShape(14.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = if (avatarMode == AvatarEngineMode.AVATAR_2D_ANIME) {
                "Configure sua OPENROUTER_API_KEY (ou URL do Backend) para conversar com a IA."
              } else {
                "Configure TAVUS_API_KEY e OPENROUTER_API_KEY nos Segredos (ou informe seu Backend Seguro)."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onOpenSettings,
              modifier = Modifier.testTag("banner_open_settings"),
            ) {
              Text("Configurar")
            }
          }
        }
      }

      AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
        Surface(
          color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = errorMessage.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = onDismissError,
              modifier = Modifier.size(32.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Fechar erro",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      LazyColumn(
        state = listState,
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (messages.isEmpty()) {
          item {
            EmptyConversationHint(
              activeModelId = activeModelId,
              avatarMode = avatarMode,
              tavusActive = tavusActive,
            )
          }
        }
        items(messages, key = { it.id }) { msg ->
          MessageBubble(
            message = msg,
            onReplay = { onReplayMessage(msg.content) },
          )
        }
        if (partialTranscript.isNotBlank()) {
          item {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = AuraEmerald.copy(alpha = 0.14f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.GraphicEq,
                  contentDescription = null,
                  tint = AuraEmerald,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = partialTranscript,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        when (continuousStatus) {
          ContinuousStatus.OFF -> {
            FilledTonalButton(
              onClick = onContinuousStartOrResume,
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("continuous_start_button"),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Conversa Contínua",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          ContinuousStatus.ACTIVE -> {
            FilledTonalButton(
              onClick = onContinuousPause,
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("continuous_pause_button"),
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = AuraEmerald.copy(alpha = 0.22f),
                contentColor = AuraEmerald,
              ),
            ) {
              Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Pausar Contínuo", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(
              onClick = onContinuousStop,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("continuous_stop_button"),
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
              ),
            ) {
              Icon(Icons.Filled.Stop, contentDescription = "Encerrar", modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("Encerrar")
            }
          }

          ContinuousStatus.PAUSED -> {
            FilledTonalButton(
              onClick = onContinuousStartOrResume,
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("continuous_resume_button"),
            ) {
              Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Retomar Contínuo", maxLines = 1)
            }
            FilledTonalButton(
              onClick = onContinuousStop,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("continuous_stop_button"),
            ) {
              Icon(Icons.Filled.Stop, contentDescription = "Encerrar", modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("Encerrar")
            }
          }
        }

        if (assistantState == AssistantState.SPEAKING || assistantState == AssistantState.THINKING) {
          FilledTonalButton(
            onClick = onInterruptSpeech,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("interrupt_speech_button"),
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = AuraRose.copy(alpha = 0.2f),
              contentColor = AuraRose,
            ),
          ) {
            Icon(Icons.Filled.Stop, contentDescription = stringResource(R.string.cd_interrupt_speech), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Interromper")
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val micActive = if (isFullWebRtcMode) !webrtcMicMuted else assistantState == AssistantState.LISTENING
        FilledIconButton(
          onClick = onMicClick,
          modifier = Modifier
            .size(48.dp)
            .testTag("mic_button"),
          colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (micActive) AuraEmerald else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (micActive) Color(0xFF04261B) else MaterialTheme.colorScheme.onSurface,
          ),
        ) {
          Icon(
            imageVector = if (isFullWebRtcMode && webrtcMicMuted) Icons.Filled.MicOff
            else if (!isFullWebRtcMode && micActive) Icons.Filled.MicOff
            else Icons.Filled.Mic,
            contentDescription = stringResource(R.string.cd_mic_button),
          )
        }

        OutlinedTextField(
          value = textInput,
          onValueChange = onTextInputChange,
          placeholder = {
            Text(
              text = stringResource(R.string.input_placeholder),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          ),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions = KeyboardActions(
            onSend = {
              if (textInput.isNotBlank()) onSendText()
            },
          ),
          modifier = Modifier
            .weight(1f)
            .testTag("message_input_field"),
        )

        FilledIconButton(
          onClick = onSendText,
          enabled = textInput.isNotBlank(),
          modifier = Modifier
            .size(48.dp)
            .testTag("send_message_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = stringResource(R.string.cd_send_message),
          )
        }
      }
    }
  }
}

@Composable
private fun MessageBubble(
  message: MessageEntity,
  onReplay: () -> Unit,
) {
  val isUser = message.role == "user"
  val timeStr = remember(message.timestamp) {
    SimpleDateFormat("HH:mm", Locale.forLanguageTag("pt-BR")).format(Date(message.timestamp))
  }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isUser) 18.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 18.dp,
      ),
      color = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
      } else {
        MaterialTheme.colorScheme.surfaceVariant
      },
      modifier = Modifier.widthIn(max = 320.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
        Text(
          text = message.content,
          style = MaterialTheme.typography.bodyLarge,
          color = if (isUser) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.onSurface
          },
        )
        Spacer(Modifier.height(4.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = if (!isUser && message.modelUsed.isNotBlank()) {
              "$timeStr • ${message.modelUsed.substringAfterLast('/')}"
            } else {
              timeStr
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (!isUser && message.content.isNotBlank() && message.content != "…") {
            IconButton(
              onClick = onReplay,
              modifier = Modifier
                .size(32.dp)
                .testTag("replay_message_${message.id}"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.cd_replay_message),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyConversationHint(
  activeModelId: String,
  avatarMode: AvatarEngineMode,
  tavusActive: Boolean,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 8.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.AutoAwesome,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Pronta para conversar em português",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Text(
        text = when {
          tavusActive ->
            "Sessão Tavus WebRTC ativa. Fale pelo microfone ou envie mensagens abaixo com OpenRouter."
          avatarMode == AvatarEngineMode.AVATAR_2D_ANIME ->
            "Modo 2D Anime ativo com sincronização labial em tempo real e baixo consumo de memória. Fale ou digite abaixo."
          else ->
            "Toque em 'Iniciar Sessão' para validar a réplica r4b03c679d42 na Tavus, ou alterne para 2D Anime a qualquer momento."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (activeModelId.isNotBlank()) {
        Text(
          text = "Cérebro OpenRouter ativo: $activeModelId",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}
