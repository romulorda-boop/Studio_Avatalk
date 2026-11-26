package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.data.openrouter.OpenRouterClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

class VoiceInputManager(
  private val context: Context,
  private val openRouterClient: OpenRouterClient,
  private val scope: CoroutineScope,
  private val onTranscriptFinal: (String) -> Unit,
  private val onTranscriptPartial: (String) -> Unit,
  private val onError: (String) -> Unit,
) {
  private var speechRecognizer: SpeechRecognizer? = null
  private var audioRecordJob: Job? = null
  @Volatile private var isListeningActive = false
  @Volatile private var echoMuted = false

  private val _micLevel = MutableStateFlow(0f)
  val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

  fun setEchoMuted(muted: Boolean) {
    echoMuted = muted
    if (muted && isListeningActive) {
      stopListening()
    }
  }

  fun startNativePtBrListening() {
    if (echoMuted) return
    stopListening()

    if (!SpeechRecognizer.isRecognitionAvailable(context)) {
      onError("Reconhecimento de voz nativo indisponível neste dispositivo. Use o campo de texto ou um modelo de áudio OpenRouter.")
      return
    }

    scope.launch(Dispatchers.Main) {
      val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
      speechRecognizer = recognizer
      isListeningActive = true

      recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
          val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
          _micLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
          _micLevel.value = 0f
        }

        override fun onError(error: Int) {
          isListeningActive = false
          _micLevel.value = 0f
          val msg = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Erro de captura de áudio."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permissão de microfone necessária."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Erro de rede no reconhecimento de voz."
            SpeechRecognizer.ERROR_NO_MATCH -> "" // normal silence timeout
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ""
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Reconhecedor ocupado, tente novamente."
            else -> "Erro no reconhecimento de voz ($error)."
          }
          if (msg.isNotEmpty()) {
            onError(msg)
          } else if (!echoMuted) {
            // Silent timeout -> notify empty so continuous mode can gently re-arm or idle
            onTranscriptFinal("")
          }
        }

        override fun onResults(results: Bundle?) {
          isListeningActive = false
          _micLevel.value = 0f
          if (echoMuted) return
          val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          val text = matches?.firstOrNull()?.trim().orEmpty()
          onTranscriptFinal(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
          if (echoMuted) return
          val partial = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
          if (partial.isNotEmpty()) onTranscriptPartial(partial)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
      })

      val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
      }
      recognizer.startListening(intent)
    }
  }

  @SuppressLint("MissingPermission")
  fun startOpenRouterAudioCapture(
    apiKey: String,
    sttModelId: String,
  ) {
    if (echoMuted) return
    stopListening()
    isListeningActive = true

    audioRecordJob = scope.launch(Dispatchers.IO) {
      val sampleRate = 16000
      val bufSize = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(4096)

      val recorder = runCatching {
        AudioRecord(
          MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          sampleRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          bufSize,
        )
      }.getOrNull()

      if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
        isListeningActive = false
        withContext(Dispatchers.Main) {
          onError("Não foi possível iniciar a captura do microfone.")
        }
        return@launch
      }

      val pcmStream = ByteArrayOutputStream()
      val readBuf = ShortArray(bufSize / 2)
      var heardVoice = false
      var silentFrames = 0
      val maxFrames = (sampleRate * 15) / readBuf.size // 15s cap

      try {
        recorder.startRecording()
        var frameCount = 0
        while (isActive && isListeningActive && !echoMuted && frameCount < maxFrames) {
          val read = recorder.read(readBuf, 0, readBuf.size)
          if (read <= 0) continue
          frameCount++

          var sumSq = 0.0
          val byteBuf = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
          for (i in 0 until read) {
            val s = readBuf[i]
            byteBuf.putShort(s)
            val f = s / 32768.0
            sumSq += f * f
          }
          pcmStream.write(byteBuf.array())

          val rms = sqrt(sumSq / read).toFloat()
          _micLevel.value = (rms * 6f).coerceIn(0f, 1f)

          if (rms > 0.03f) {
            heardVoice = true
            silentFrames = 0
          } else if (heardVoice) {
            silentFrames++
            if (silentFrames > 14) { // ~1.1s silence after speaking
              break
            }
          }
        }
      } finally {
        _micLevel.value = 0f
        isListeningActive = false
        runCatching {
          recorder.stop()
          recorder.release()
        }
      }

      if (!heardVoice || echoMuted) {
        withContext(Dispatchers.Main) { onTranscriptFinal("") }
        return@launch
      }

      val wavBytes = wrapPcmAsWav(pcmStream.toByteArray(), sampleRate = sampleRate, channels = 1)
      withContext(Dispatchers.Main) { onTranscriptPartial("Transcrevendo áudio via OpenRouter…") }
      val result = openRouterClient.transcribeWavAudio(apiKey, sttModelId, wavBytes)
      withContext(Dispatchers.Main) {
        result.onSuccess { text ->
          onTranscriptFinal(text)
        }.onFailure { err ->
          onError(err.localizedMessage ?: "Falha na transcrição OpenRouter.")
        }
      }
    }
  }

  fun stopListening() {
    isListeningActive = false
    _micLevel.value = 0f
    audioRecordJob?.cancel()
    audioRecordJob = null
    scope.launch(Dispatchers.Main) {
      runCatching {
        speechRecognizer?.stopListening()
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
      }
      speechRecognizer = null
    }
  }

  private fun wrapPcmAsWav(pcmData: ByteArray, sampleRate: Int, channels: Int): ByteArray {
    val byteRate = sampleRate * channels * 2
    val totalDataLen = pcmData.size + 36
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
      put("RIFF".toByteArray(Charsets.US_ASCII))
      putInt(totalDataLen)
      put("WAVE".toByteArray(Charsets.US_ASCII))
      put("fmt ".toByteArray(Charsets.US_ASCII))
      putInt(16)
      putShort(1) // PCM
      putShort(channels.toShort())
      putInt(sampleRate)
      putInt(byteRate)
      putShort((channels * 2).toShort())
      putShort(16)
      put("data".toByteArray(Charsets.US_ASCII))
      putInt(pcmData.size)
    }.array()
    return header + pcmData
  }
}
