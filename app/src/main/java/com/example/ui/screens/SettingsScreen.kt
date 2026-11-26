package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.gemini.GeminiAiClient
import com.example.domain.model.AiProvider
import com.example.domain.model.AssistantPersonality
import com.example.domain.model.GraphicQualityMode
import com.example.domain.model.OpenRouterModelInfo
import com.example.ui.AuraViewModel
import com.example.ui.theme.AuraAmber
import com.example.ui.theme.AuraEmerald
import com.example.ui.theme.AuraRose

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  viewModel: AuraViewModel,
  onBack: () -> Unit,
  onOpenHistory: () -> Unit,
) {
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val catalogModels by viewModel.catalogModels.collectAsStateWithLifecycle()
  val isLoadingModels by viewModel.isLoadingModels.collectAsStateWithLifecycle()
  val connectionTestResult by viewModel.connectionTestResult.collectAsStateWithLifecycle()
  val isTestingConnection by viewModel.isTestingConnection.collectAsStateWithLifecycle()
  val geminiTestResult by viewModel.geminiTestResult.collectAsStateWithLifecycle()
  val isTestingGemini by viewModel.isTestingGemini.collectAsStateWithLifecycle()
  val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
  val ttsEngineStatus by viewModel.ttsEngineStatus.collectAsStateWithLifecycle()

  var apiKeyInput by remember(settings.openRouterApiKey) { mutableStateOf(settings.openRouterApiKey) }
  var showApiKey by rememberSaveable { mutableStateOf(false) }

  var modelSearch by rememberSaveable { mutableStateOf("") }
  var showPaidChatModels by rememberSaveable { mutableStateOf(false) }
  var expandChatSelector by rememberSaveable { mutableStateOf(false) }
  var expandSttSelector by rememberSaveable { mutableStateOf(false) }
  var expandTtsSelector by rememberSaveable { mutableStateOf(false) }
  var expandVoiceSelector by rememberSaveable { mutableStateOf(false) }

  var personaName by remember(settings.personality.name) { mutableStateOf(settings.personality.name) }
  var personaTraits by remember(settings.personality.traits) { mutableStateOf(settings.personality.traits) }
  var personaBehavior by remember(settings.personality.behavior) { mutableStateOf(settings.personality.behavior) }
  var personaStyle by remember(settings.personality.communicationStyle) { mutableStateOf(settings.personality.communicationStyle) }
  var personaInstructions by remember(settings.personality.customInstructions) { mutableStateOf(settings.personality.customInstructions) }
  var personalitySavedNotice by remember { mutableStateOf(false) }

  var showWipeConfirmDialog by rememberSaveable { mutableStateOf(false) }

  val selectedChatInfo = remember(catalogModels, settings.chatModelId) {
    catalogModels.firstOrNull { it.id == settings.chatModelId }
  }
  val selectedSttInfo = remember(catalogModels, settings.sttModelId) {
    catalogModels.firstOrNull { it.id == settings.sttModelId }
  }
  val selectedTtsInfo = remember(catalogModels, settings.ttsModelId) {
    catalogModels.firstOrNull { it.id == settings.ttsModelId }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Configurações") },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 0. Avatar Padrão do Aura (Ativo Automaticamente)
      SettingsSectionCard(
        title = "Avatar Padrão do Aura",
        icon = Icons.Filled.Face,
      ) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("default_avatar_card"),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Image(
              painter = painterResource(id = R.drawable.img_clara_2d),
              contentDescription = "Avatar padrão ${settings.personality.name}",
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .border(
                  width = 2.dp,
                  color = MaterialTheme.colorScheme.primary,
                  shape = CircleShape,
                ),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Avatar Padrão Ativo (${settings.personality.name})",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Carregado automaticamente com animação local, piscadas, movimentos oculares, expressões faciais e sincronização labial em tempo real.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      SettingsSectionCard(
        title = "Desempenho e Qualidade (Android 4 GB RAM)",
        icon = Icons.Filled.Speed,
      ) {
        Text(
          text = "Otimizado para Moto G17 (Android 15). Padrão Econômico reduz consumo de memória e bateria.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GraphicQualityMode.entries.forEach { quality ->
            FilterChip(
              selected = settings.graphicQuality == quality,
              onClick = { viewModel.setGraphicQuality(quality) },
              label = { Text(quality.labelPt, maxLines = 1) },
              modifier = Modifier
                .weight(1f)
                .testTag("quality_${quality.jsName}"),
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Redução automática de qualidade", style = MaterialTheme.typography.bodyMedium)
            Text(
              text = "Reduz FPS e resolução automaticamente se o dispositivo aquecer ou perder quadros.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = settings.autoReduceQuality,
            onCheckedChange = viewModel::setAutoReduceQuality,
            modifier = Modifier.testTag("auto_reduce_quality_switch"),
          )
        }
      }

      // 2. Cérebro Principal de IA (Gemini Firebase AI Logic vs OpenRouter)
      SettingsSectionCard(
        title = "Cérebro Principal de IA",
        icon = Icons.Filled.Psychology,
      ) {
        Text(
          text = "Escolha entre o Gemini integrado (sem necessidade de API Key) ou OpenRouter.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          AiProvider.entries.forEach { provider ->
            val selected = settings.aiProvider == provider
            Surface(
              onClick = { viewModel.setAiProvider(provider) },
              shape = RoundedCornerShape(12.dp),
              color = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_provider_${provider.jsName}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                RadioButton(
                  selected = selected,
                  onClick = { viewModel.setAiProvider(provider) },
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(provider.labelPt, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                  Text(
                    text = if (provider == AiProvider.GEMINI_FIREBASE) {
                      "Usa Firebase AI Logic + App Check com streaming em tempo real e resposta rápida em pt-BR."
                    } else {
                      "Usa sua chave OpenRouter para acessar modelos gratuitos ou pagos."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        if (settings.aiProvider == AiProvider.GEMINI_FIREBASE) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
          Text("Modelo Gemini", style = MaterialTheme.typography.labelLarge)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GeminiAiClient.SUPPORTED_MODELS.forEach { option ->
              val selected = settings.geminiModelId == option.id
              Surface(
                onClick = { viewModel.setGeminiModel(option.id) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) {
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                  MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("gemini_model_${option.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  RadioButton(
                    selected = selected,
                    onClick = { viewModel.setGeminiModel(option.id) },
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(option.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                      text = option.description,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (option.isFreeTierFriendly) AuraEmerald.copy(alpha = 0.16f) else AuraAmber.copy(alpha = 0.16f),
                  ) {
                    Text(
                      text = if (option.isFreeTierFriendly) "Grátis" else "Blaze",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (option.isFreeTierFriendly) AuraEmerald else AuraAmber,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
              }
            }
          }

          OutlinedButton(
            onClick = viewModel::testGeminiConnection,
            enabled = !isTestingGemini,
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .testTag("test_gemini_button"),
          ) {
            if (isTestingGemini) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(Modifier.width(6.dp))
            }
            Text("Testar Conexão Gemini")
          }

          geminiTestResult?.let { res ->
            Surface(
              color = if (res.success) AuraEmerald.copy(alpha = 0.14f) else AuraRose.copy(alpha = 0.14f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = if (res.success) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                  contentDescription = null,
                  tint = if (res.success) AuraEmerald else AuraRose,
                  modifier = Modifier.size(20.dp),
                )
                Column {
                  Text(res.message, style = MaterialTheme.typography.bodySmall)
                  res.remainingCredits?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                }
              }
            }
          }
        }
      }

      // 3. OpenRouter API Key & Connection Test
      SettingsSectionCard(
        title = "OpenRouter — Chaves e Modelos Extras",
        icon = Icons.Filled.Key,
      ) {
        Text(
          text = "Opcional quando Gemini estiver selecionado. Necessário apenas se você escolher OpenRouter.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = apiKeyInput,
          onValueChange = { apiKeyInput = it },
          label = { Text("API Key do OpenRouter") },
          placeholder = { Text("sk-or-v1-...") },
          singleLine = true,
          visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
          trailingIcon = {
            IconButton(onClick = { showApiKey = !showApiKey }) {
              Icon(
                imageVector = if (showApiKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = if (showApiKey) "Ocultar chave" else "Mostrar chave",
              )
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("openrouter_key_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = { viewModel.saveApiKey(apiKeyInput) },
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("save_api_key_button"),
          ) {
            Text("Salvar Chave")
          }
          OutlinedButton(
            onClick = {
              viewModel.saveApiKey(apiKeyInput)
              viewModel.testOpenRouterConnection(apiKeyInput)
            },
            enabled = !isTestingConnection,
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("test_connection_button"),
          ) {
            if (isTestingConnection) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(Modifier.width(6.dp))
            }
            Text("Testar Conexão")
          }
        }
        connectionTestResult?.let { res ->
          Surface(
            color = if (res.success) AuraEmerald.copy(alpha = 0.14f) else AuraRose.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = if (res.success) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (res.success) AuraEmerald else AuraRose,
                modifier = Modifier.size(20.dp),
              )
              Column {
                Text(
                  text = res.message,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (!res.remainingCredits.isNullOrBlank()) {
                  Text(
                    text = "Limite restante: ${res.remainingCredits}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      // 3. Independent Model Selection (Chat / STT / TTS)
      SettingsSectionCard(
        title = "Seleção Independente de Modelos",
        icon = Icons.Filled.Psychology,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${catalogModels.count { it.isFree }} gratuitos / ${catalogModels.size} no catálogo",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
          TextButton(
            onClick = viewModel::refreshModelCatalog,
            enabled = !isLoadingModels,
            modifier = Modifier.testTag("refresh_models_button"),
          ) {
            if (isLoadingModels) {
              CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            } else {
              Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text("Atualizar catálogo")
          }
        }

        val anyPaidSelected = (selectedChatInfo != null && !selectedChatInfo.isFree) ||
          (selectedSttInfo != null && !selectedSttInfo.isFree) ||
          (selectedTtsInfo != null && !selectedTtsInfo.isFree)
        if (anyPaidSelected) {
          CostWarningBanner("Atenção: você selecionou um modelo pago na OpenRouter. O uso gerará cobrança em seus créditos.")
        }

        ModelAccordionHeader(
          label = "Modelo de Conversação (Chat)",
          selectedTitle = settings.chatModelId.ifBlank { "Auto (melhor gratuito)" },
          isFreeBadge = selectedChatInfo?.isFree ?: true,
          expanded = expandChatSelector,
          onClick = { expandChatSelector = !expandChatSelector },
          testTag = "expand_chat_models",
        )
        AnimatedVisibility(visible = expandChatSelector) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FilterChip(
                selected = !showPaidChatModels,
                onClick = { showPaidChatModels = false },
                label = { Text("Somente Gratuitos") },
              )
              FilterChip(
                selected = showPaidChatModels,
                onClick = { showPaidChatModels = true },
                label = { Text("Incluir Pagos") },
              )
            }
            OutlinedTextField(
              value = modelSearch,
              onValueChange = { modelSearch = it },
              label = { Text("Buscar modelo") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            val filteredChat = catalogModels.filter { m ->
              m.supportsTextOutput &&
                (showPaidChatModels || m.isFree) &&
                (modelSearch.isBlank() || m.name.contains(modelSearch, true) || m.id.contains(modelSearch, true))
            }.take(30)

            if (filteredChat.isEmpty()) {
              Text(
                text = "Nenhum modelo encontrado com os filtros atuais.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              filteredChat.forEach { m ->
                ModelRadioRow(
                  model = m,
                  selected = settings.chatModelId == m.id,
                  onSelect = { viewModel.setChatModel(m.id) },
                )
              }
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        ModelAccordionHeader(
          label = "Transcrição de Voz",
          selectedTitle = if (settings.sttModelId == "native-pt-br") "Reconhecimento Nativo Android (pt-BR)" else settings.sttModelId,
          isFreeBadge = settings.sttModelId == "native-pt-br" || (selectedSttInfo?.isFree == true),
          expanded = expandSttSelector,
          onClick = { expandSttSelector = !expandSttSelector },
          testTag = "expand_stt_models",
        )
        AnimatedVisibility(visible = expandSttSelector) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            NativeOptionRadioRow(
              title = "Reconhecimento Nativo Android (pt-BR)",
              subtitle = "Gratuito • Tempo real com resultados parciais",
              selected = settings.sttModelId == "native-pt-br",
              onSelect = { viewModel.setSttModel("native-pt-br") },
            )
            val sttModels = catalogModels.filter { it.supportsAudioInput }
            sttModels.take(15).forEach { m ->
              ModelRadioRow(
                model = m,
                selected = settings.sttModelId == m.id,
                onSelect = { viewModel.setSttModel(m.id) },
              )
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        ModelAccordionHeader(
          label = "Voz (Síntese de Fala)",
          selectedTitle = if (settings.ttsModelId == "native-tts-pt-br") "Speech Synthesis Nativo (pt-BR)" else settings.ttsModelId,
          isFreeBadge = settings.ttsModelId == "native-tts-pt-br" || (selectedTtsInfo?.isFree == true),
          expanded = expandTtsSelector,
          onClick = { expandTtsSelector = !expandTtsSelector },
          testTag = "expand_tts_models",
        )
        AnimatedVisibility(visible = expandTtsSelector) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            NativeOptionRadioRow(
              title = "Speech Synthesis Nativo (pt-BR)",
              subtitle = "Síntese de fala em português com sincronização labial no avatar",
              selected = settings.ttsModelId == "native-tts-pt-br",
              onSelect = { viewModel.setTtsModel("native-tts-pt-br") },
            )
          }
        }
      }

      // 4. Voice & Volume
      SettingsSectionCard(
        title = "Áudio, Volume e Voz",
        icon = Icons.Filled.RecordVoiceOver,
      ) {
        Text(
          text = ttsEngineStatus,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(
          onClick = { expandVoiceSelector = !expandVoiceSelector },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = settings.ttsVoiceName.ifBlank { "Voz padrão pt-BR" },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Icon(
            imageVector = if (expandVoiceSelector) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = null,
          )
        }
        AnimatedVisibility(visible = expandVoiceSelector) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            availableVoices.take(12).forEach { v ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                RadioButton(
                  selected = settings.ttsVoiceName == v.id,
                  onClick = { viewModel.setTtsVoice(v.id) },
                )
                Text(
                  text = v.displayName,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Volume da assistente", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = "${(settings.volume * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Slider(
          value = settings.volume,
          onValueChange = viewModel::setVolume,
          valueRange = 0f..1f,
          modifier = Modifier.testTag("settings_volume_slider"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Velocidade da fala", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = String.format("%.1fx", settings.speechRate),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Slider(
          value = settings.speechRate,
          onValueChange = viewModel::setSpeechRate,
          valueRange = 0.6f..1.6f,
          modifier = Modifier.testTag("settings_speech_rate_slider"),
        )
      }

      // 5. Configurable Personality
      SettingsSectionCard(
        title = "Personalidade da Personagem",
        icon = Icons.Filled.RecordVoiceOver,
      ) {
        OutlinedTextField(
          value = personaName,
          onValueChange = { personaName = it },
          label = { Text("Nome da assistente") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("persona_name_input"),
        )
        OutlinedTextField(
          value = personaTraits,
          onValueChange = { personaTraits = it },
          label = { Text("Personalidade") },
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = personaBehavior,
          onValueChange = { personaBehavior = it },
          label = { Text("Comportamento") },
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = personaStyle,
          onValueChange = { personaStyle = it },
          label = { Text("Estilo de comunicação") },
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = personaInstructions,
          onValueChange = { personaInstructions = it },
          label = { Text("Instruções personalizadas") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
        Button(
          onClick = {
            viewModel.savePersonality(
              AssistantPersonality(
                name = personaName,
                traits = personaTraits,
                behavior = personaBehavior,
                communicationStyle = personaStyle,
                customInstructions = personaInstructions,
              ),
            )
            personalitySavedNotice = true
          },
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("save_personality_button"),
        ) {
          Text(if (personalitySavedNotice) "Personalidade salva!" else "Salvar Personalidade")
        }
      }

      // 6. Memory, History & Privacy Wipe
      SettingsSectionCard(
        title = "Memória, Histórico e Privacidade",
        icon = Icons.Filled.Memory,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Memória contextual", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Lembra preferências e fatos localmente para contextualizar suas conversas.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = settings.memoryEnabled,
            onCheckedChange = viewModel::setMemoryEnabled,
            modifier = Modifier.testTag("memory_enabled_switch"),
          )
        }

        OutlinedButton(
          onClick = onOpenHistory,
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize(),
        ) {
          Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Gerenciar Histórico e Memórias")
        }

        Button(
          onClick = { showWipeConfirmDialog = true },
          colors = ButtonDefaults.buttonColors(
            containerColor = AuraRose.copy(alpha = 0.18f),
            contentColor = AuraRose,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("wipe_all_data_button"),
        ) {
          Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("Apagar Todos os Dados")
        }
      }

      Spacer(Modifier.height(16.dp))
    }
  }

  if (showWipeConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showWipeConfirmDialog = false },
      title = { Text("Apagar todos os dados?") },
      text = {
        Text("Isso removerá permanentemente todas as conversas, memórias contextuais, configurações e credenciais salvas neste dispositivo.")
      },
      confirmButton = {
        TextButton(
          onClick = {
            showWipeConfirmDialog = false
            viewModel.wipeAllLocalData()
            onBack()
          },
        ) {
          Text("Apagar tudo", color = AuraRose)
        }
      },
      dismissButton = {
        TextButton(onClick = { showWipeConfirmDialog = false }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  icon: ImageVector,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
      }
      content()
    }
  }
}

@Composable
private fun CostWarningBanner(text: String) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = AuraAmber.copy(alpha = 0.16f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(Icons.Filled.Warning, contentDescription = null, tint = AuraAmber, modifier = Modifier.size(18.dp))
      Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
  }
}

@Composable
private fun ModelAccordionHeader(
  label: String,
  selectedTitle: String,
  isFreeBadge: Boolean,
  expanded: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(
          text = selectedTitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(Modifier.width(8.dp))
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isFreeBadge) AuraEmerald.copy(alpha = 0.18f) else AuraAmber.copy(alpha = 0.18f),
      ) {
        Text(
          text = if (isFreeBadge) "GRÁTIS" else "PAGO",
          style = MaterialTheme.typography.labelSmall,
          color = if (isFreeBadge) AuraEmerald else AuraAmber,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
      Icon(
        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
        contentDescription = null,
      )
    }
  }
}

@Composable
private fun ModelRadioRow(
  model: OpenRouterModelInfo,
  selected: Boolean,
  onSelect: () -> Unit,
) {
  Surface(
    onClick = onSelect,
    shape = RoundedCornerShape(12.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    },
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      RadioButton(selected = selected, onClick = onSelect)
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = model.name,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${model.id} • ${model.modalityLabel}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (model.isFree) AuraEmerald.copy(alpha = 0.16f) else AuraAmber.copy(alpha = 0.16f),
      ) {
        Text(
          text = if (model.isFree) "Grátis" else String.format("$%.2f/M", model.promptPricePerMillion),
          style = MaterialTheme.typography.labelSmall,
          color = if (model.isFree) AuraEmerald else AuraAmber,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun NativeOptionRadioRow(
  title: String,
  subtitle: String,
  selected: Boolean,
  onSelect: () -> Unit,
) {
  Surface(
    onClick = onSelect,
    shape = RoundedCornerShape(12.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    },
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      RadioButton(selected = selected, onClick = onSelect)
      Column(modifier = Modifier.weight(1f)) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = AuraEmerald)
      }
    }
  }
}
