package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.openrouter.OpenRouterClient
import com.example.domain.model.OpenRouterModelInfo
import com.example.domain.model.VisemeWeights
import com.example.voice.lipsync.PtBrVisemeAnalyzer
import com.example.voice.lipsync.WavPcmData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class VoiceOption(
  val id: String,
  val displayName: String,
  val isNetwork: Boolean,
)

class TtsAudioPlayer(
  private val context: Context,
  private val openRouterClient: OpenRouterClient,
  private val scope: CoroutineScope,
  private val onVisemeFrame: (VisemeWeights) -> Unit,
  private val onSpeakingStateChanged: (Boolean) -> Unit,
) {
  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private val ttsInitWaiters = CompletableDeferred<Boolean>()
  private val pendingSynth = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
  private val pendingSpeak = ConcurrentHashMap<String, Pair<String, CompletableDeferred<Boolean>>>()

  private val playbackMutex = Mutex()
  private var currentAudioTrack: AudioTrack? = null
  private var currentPlayJob: Job? = null
  @Volatile private var interrupted = false
  @Volatile private var currentVolume: Float = 0.9f

  private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
  val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

  private val _ttsEngineStatus = MutableStateFlow("Inicializando voz pt-BR...")
  val ttsEngineStatus: StateFlow<String> = _ttsEngineStatus.asStateFlow()

  init {
    tts = TextToSpeech(context.applicationContext) { status ->
      if (status == TextToSpeech.SUCCESS) {
        val ptBr = Locale("pt", "BR")
        val langResult = tts?.setLanguage(ptBr)
        ttsReady = langResult != TextToSpeech.LANG_MISSING_DATA &&
          langResult != TextToSpeech.LANG_NOT_SUPPORTED
        if (!ttsReady) {
          tts?.language = Locale.getDefault()
        }
        loadAvailablePtBrVoices()
        _ttsEngineStatus.value = if (ttsReady) {
          "Voz nativa pt-BR pronta"
        } else {
          "Voz pt-BR ausente no dispositivo — usando idioma padrão"
        }
        ttsInitWaiters.complete(true)
      } else {
        ttsReady = false
        _ttsEngineStatus.value = "Motor TTS nativo indisponível neste dispositivo"
        ttsInitWaiters.complete(false)
      }
    }

    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
      override fun onStart(utteranceId: String?) {}

      override fun onDone(utteranceId: String?) {
        utteranceId?.let { id ->
          pendingSynth.remove(id)?.complete(true)
          pendingSpeak.remove(id)?.second?.complete(true)
        }
      }

      @Deprecated("Deprecated in Java")
      override fun onError(utteranceId: String?) {
        utteranceId?.let { id ->
          pendingSynth.remove(id)?.complete(false)
          pendingSpeak.remove(id)?.second?.complete(false)
        }
      }

      override fun onError(utteranceId: String?, errorCode: Int) {
        utteranceId?.let { id ->
          pendingSynth.remove(id)?.complete(false)
          pendingSpeak.remove(id)?.second?.complete(false)
        }
      }

      override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
        val pair = utteranceId?.let { pendingSpeak[it] } ?: return
        val text = pair.first
        if (start in text.indices) {
          onVisemeFrame(PtBrVisemeAnalyzer.visemeForCharacter(text[start]))
        }
      }
    })
  }

  private fun loadAvailablePtBrVoices() {
    val engine = tts ?: return
    val voices: Set<Voice> = runCatching { engine.voices }.getOrDefault(emptySet())
    val ptVoices = voices
      .filter { it.locale.language.equals("pt", ignoreCase = true) }
      .sortedWith(compareByDescending<Voice> { it.locale.country == "BR" }.thenBy { it.quality })
      .map { v ->
        val tag = if (v.isNetworkConnectionRequired) "Online" else "Offline"
        VoiceOption(
          id = v.name,
          displayName = "${v.locale.displayName} (${v.name.takeLast(12)}, $tag)",
          isNetwork = v.isNetworkConnectionRequired,
        )
      }
    _availableVoices.value = ptVoices
  }

  fun setVolume(volume: Float) {
    currentVolume = volume.coerceIn(0f, 1f)
    runCatching {
      currentAudioTrack?.setVolume(currentVolume)
    }
  }

  suspend fun speakSentence(
    text: String,
    apiKey: String,
    ttsModelInfo: OpenRouterModelInfo?,
    ttsModelId: String,
    voiceName: String,
    speechRate: Float,
    volume: Float,
  ) {
    val cleanText = sanitizeForSpeech(text)
    if (cleanText.isBlank()) return

    currentVolume = volume.coerceIn(0f, 1f)
    interrupted = false

    playbackMutex.withLock {
      if (interrupted) return
      onSpeakingStateChanged(true)

      try {
        // 1. Try OpenRouter audio output ONLY if a compatible audio-output model is selected
        if (ttsModelId != "native-tts-pt-br" &&
          ttsModelInfo != null &&
          ttsModelInfo.supportsAudioOutput &&
          apiKey.isNotBlank()
        ) {
          val openRouterVoice = if (voiceName in listOf("alloy", "echo", "fable", "onyx", "nova", "shimmer")) {
            voiceName
          } else {
            "nova"
          }
          val audioRes = openRouterClient.generateSpeechFromText(
            apiKey = apiKey,
            modelId = ttsModelId,
            textToSpeak = cleanText,
            voiceName = openRouterVoice,
          )
          val bytes = audioRes.getOrNull()?.audioBytes
          if (bytes != null && bytes.size > 64 && !interrupted) {
            val pcm = PtBrVisemeAnalyzer.parseRawPcm16(bytes, sampleRate = 24000)
            playPcmWithLipSync(pcm, cleanText)
            return
          }
        }

        // 2. Native Android Speech Synthesis (free, offline/local pt-BR)
        ttsInitWaiters.await()
        val engine = tts ?: return
        withContext(Dispatchers.Main) {
          engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.6f))
          if (voiceName.isNotBlank()) {
            val match = runCatching {
              engine.voices.firstOrNull { it.name == voiceName }
            }.getOrNull()
            if (match != null) {
              engine.voice = match
            }
          }
        }

        // Synthesize to temporary WAV in cacheDir so we get real PCM audio + frame-accurate lip-sync,
        // and immediately delete the temp file afterwards (never storing audio permanently).
        val tempFile = File(context.cacheDir, "tts_${UUID.randomUUID()}.wav")
        val uttId = UUID.randomUUID().toString()
        val synthDeferred = CompletableDeferred<Boolean>()
        pendingSynth[uttId] = synthDeferred

        val synthStatus = withContext(Dispatchers.Main) {
          engine.synthesizeToFile(cleanText, Bundle(), tempFile, uttId)
        }

        val synthOk = if (synthStatus == TextToSpeech.SUCCESS) {
          synthDeferred.await()
        } else {
          pendingSynth.remove(uttId)
          false
        }

        if (synthOk && tempFile.exists() && tempFile.length() > 44 && !interrupted) {
          val wavBytes = tempFile.readBytes()
          tempFile.delete()
          val pcm = PtBrVisemeAnalyzer.parseWavFileBytes(wavBytes)
          if (pcm != null && pcm.samples.isNotEmpty()) {
            playPcmWithLipSync(pcm, cleanText)
            return
          }
        } else {
          tempFile.delete()
        }

        // 3. Fallback if device TTS engine refuses synthesizeToFile
        if (!interrupted) {
          val speakId = UUID.randomUUID().toString()
          val speakDeferred = CompletableDeferred<Boolean>()
          pendingSpeak[speakId] = cleanText to speakDeferred
          withContext(Dispatchers.Main) {
            val params = Bundle().apply {
              putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
            }
            engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, speakId)
          }
          speakDeferred.await()
        }
      } finally {
        onVisemeFrame(VisemeWeights(sil = 1f))
      }
    }
  }

  private suspend fun playPcmWithLipSync(pcm: WavPcmData, textHint: String) =
    withContext(Dispatchers.IO) {
      if (interrupted || pcm.samples.isEmpty()) return@withContext
      val timeline = PtBrVisemeAnalyzer.buildTimeline(pcm, textHint, hopMs = 20)

      val channelConfig = if (pcm.channels == 2) {
        AudioFormat.CHANNEL_OUT_STEREO
      } else {
        AudioFormat.CHANNEL_OUT_MONO
      }
      val minBuf = AudioTrack.getMinBufferSize(
        pcm.sampleRate,
        channelConfig,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(4096)

      val track = AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(pcm.sampleRate)
            .setChannelMask(channelConfig)
            .build()
        )
        .setBufferSizeInBytes(maxOf(minBuf, pcm.samples.size * 2))
        .setTransferMode(AudioTrack.MODE_STATIC)
        .build()

      currentAudioTrack = track
      track.setVolume(currentVolume)
      track.write(pcm.samples, 0, pcm.samples.size)

      val totalFrames = pcm.samples.size / pcm.channels
      track.play()

      val syncJob = scope.launch(Dispatchers.Default) {
        while (isActive && !interrupted) {
          val headFrames = runCatching { track.playbackHeadPosition }.getOrDefault(0)
          val posMs = (headFrames.toLong() * 1000L) / pcm.sampleRate
          onVisemeFrame(timeline.sampleAt(posMs))
          if (headFrames >= totalFrames) break
          delay(18L)
        }
      }
      currentPlayJob = syncJob

      try {
        while (!interrupted) {
          val head = runCatching { track.playbackHeadPosition }.getOrDefault(totalFrames)
          if (head >= totalFrames || track.playState != AudioTrack.PLAYSTATE_PLAYING) break
          delay(25L)
        }
      } finally {
        syncJob.cancel()
        onVisemeFrame(VisemeWeights(sil = 1f))
        runCatching {
          if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
          track.release()
        }
        if (currentAudioTrack === track) currentAudioTrack = null
      }
    }

  fun interrupt() {
    interrupted = true
    currentPlayJob?.cancel()
    runCatching {
      currentAudioTrack?.let { track ->
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
          track.pause()
          track.flush()
          track.stop()
        }
        track.release()
      }
      currentAudioTrack = null
    }
    runCatching { tts?.stop() }
    pendingSynth.values.forEach { it.complete(false) }
    pendingSynth.clear()
    pendingSpeak.values.forEach { it.second.complete(false) }
    pendingSpeak.clear()
    onVisemeFrame(VisemeWeights(sil = 1f))
    onSpeakingStateChanged(false)
  }

  fun finishSequence() {
    onVisemeFrame(VisemeWeights(sil = 1f))
    onSpeakingStateChanged(false)
  }

  fun release() {
    interrupt()
    runCatching { tts?.shutdown() }
    tts = null
  }

  private fun sanitizeForSpeech(raw: String): String {
    return raw
      .replace(Regex("```[\\s\\S]*?```"), " ")
      .replace(Regex("[*_`#>\\[\\]]"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
  }
}
