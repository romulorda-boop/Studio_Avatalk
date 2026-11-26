package com.example.voice.lipsync

import com.example.domain.model.VisemeWeights
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class WavPcmData(
  val sampleRate: Int,
  val channels: Int,
  val samples: ShortArray,
) {
  val durationMs: Long
    get() = if (sampleRate > 0 && channels > 0) {
      (samples.size.toLong() * 1000L) / (sampleRate * channels)
    } else {
      0L
    }
}

data class LipSyncTimeline(
  val hopMs: Int,
  val frames: List<VisemeWeights>,
  val totalDurationMs: Long,
) {
  fun sampleAt(positionMs: Long): VisemeWeights {
    if (frames.isEmpty() || positionMs < 0) return VisemeWeights(sil = 1f)
    val idx = (positionMs / hopMs).toInt()
    if (idx >= frames.size) return VisemeWeights(sil = 1f)
    return frames[idx]
  }
}

object PtBrVisemeAnalyzer {
  private enum class VisemeCode { SIL, AA, E, I, O, U, FF, PP }

  private data class PhonemeToken(
    val code: VisemeCode,
    val weight: Float,
  )

  fun parseWavFileBytes(bytes: ByteArray): WavPcmData? {
    if (bytes.size < 44) return null
    val header = String(bytes, 0, 4, Charsets.US_ASCII)
    if (header != "RIFF") return null

    var sampleRate = 22050
    var channels = 1
    var bitsPerSample = 16
    var dataOffset = -1
    var dataSize = 0

    var pos = 12
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    while (pos + 8 <= bytes.size) {
      val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
      val chunkSize = bb.getInt(pos + 4)
      if (chunkSize < 0) break
      val payloadStart = pos + 8
      if (chunkId == "fmt " && payloadStart + 16 <= bytes.size) {
        channels = bb.getShort(payloadStart + 2).toInt().coerceAtLeast(1)
        sampleRate = bb.getInt(payloadStart + 4).coerceIn(8000, 96000)
        bitsPerSample = bb.getShort(payloadStart + 14).toInt()
      } else if (chunkId == "data") {
        dataOffset = payloadStart
        dataSize = min(chunkSize, bytes.size - payloadStart)
        break
      }
      pos = payloadStart + chunkSize + (chunkSize and 1)
    }

    if (dataOffset < 0 || dataSize <= 0 || bitsPerSample != 16) return null
    val sampleCount = dataSize / 2
    val samples = ShortArray(sampleCount)
    val dataBuf = ByteBuffer.wrap(bytes, dataOffset, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until sampleCount) {
      samples[i] = dataBuf.getShort()
    }
    return WavPcmData(sampleRate = sampleRate, channels = channels, samples = samples)
  }

  fun parseRawPcm16(bytes: ByteArray, sampleRate: Int = 24000): WavPcmData {
    val sampleCount = bytes.size / 2
    val samples = ShortArray(sampleCount)
    val bb = ByteBuffer.wrap(bytes, 0, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until sampleCount) {
      samples[i] = bb.getShort()
    }
    return WavPcmData(sampleRate = sampleRate, channels = 1, samples = samples)
  }

  fun buildTimeline(
    pcm: WavPcmData,
    textHint: String?,
    hopMs: Int = 20,
  ): LipSyncTimeline {
    val samplesPerFrame = max(1, (pcm.sampleRate * pcm.channels * hopMs) / 1000)
    val totalFrames = max(1, pcm.samples.size / samplesPerFrame)

    val rmsList = FloatArray(totalFrames)
    val zcrList = FloatArray(totalFrames)
    var maxRms = 0.001f

    for (f in 0 until totalFrames) {
      val start = f * samplesPerFrame
      val end = min(pcm.samples.size, start + samplesPerFrame)
      var sumSq = 0.0
      var zeroCrossings = 0
      var prev = pcm.samples[start].toInt()
      var count = 0
      var i = start
      while (i < end) {
        val v = pcm.samples[i].toFloat() / 32768f
        sumSq += v * v
        val cur = pcm.samples[i].toInt()
        if ((cur >= 0 && prev < 0) || (cur < 0 && prev >= 0)) {
          zeroCrossings++
        }
        prev = cur
        count++
        i += pcm.channels
      }
      val rms = if (count > 0) sqrt(sumSq / count).toFloat() else 0f
      val zcr = if (count > 1) zeroCrossings.toFloat() / count else 0f
      rmsList[f] = rms
      zcrList[f] = zcr
      if (rms > maxRms) maxRms = rms
    }

    // Normalize RMS gently (prevent quiet utterances from barely moving lips)
    val normScale = 1f / max(0.08f, maxRms * 0.85f)
    val energyList = FloatArray(totalFrames) { idx ->
      val normalized = (rmsList[idx] * normScale).coerceIn(0f, 1f)
      if (normalized < 0.055f) 0f else normalized
    }

    // Locate first and last voiced frames so text visemes align with actual speech
    val firstActive = energyList.indexOfFirst { it > 0.06f }.let { if (it < 0) 0 else it }
    val lastActive = energyList.indexOfLast { it > 0.06f }.let { if (it < firstActive) totalFrames - 1 else it }
    val activeSpan = max(1, lastActive - firstActive + 1)

    val tokens = if (!textHint.isNullOrBlank()) tokenizePtBr(textHint) else emptyList()
    val totalTokenWeight = tokens.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)

    // Precompute token at normalized active progress
    val tokenAtProgress: (Float) -> VisemeCode = { progress ->
      if (tokens.isEmpty()) {
        VisemeCode.AA
      } else {
        val targetW = progress.coerceIn(0f, 0.9999f) * totalTokenWeight
        var acc = 0f
        var chosen = tokens.last().code
        for (tok in tokens) {
          acc += tok.weight
          if (targetW <= acc) {
            chosen = tok.code
            break
          }
        }
        chosen
      }
    }

    val frames = ArrayList<VisemeWeights>(totalFrames)
    for (f in 0 until totalFrames) {
      val e = energyList[f]
      val z = zcrList[f]
      if (e <= 0.01f) {
        frames.add(VisemeWeights(sil = 1f))
        continue
      }

      val code = if (tokens.isNotEmpty() && f in firstActive..lastActive) {
        val prog = (f - firstActive).toFloat() / activeSpan.toFloat()
        tokenAtProgress(prog)
      } else {
        // Pure audio-spectral fallback when phoneme/text hint isn't available
        when {
          z > 0.24f && e < 0.48f -> VisemeCode.FF
          e > 0.65f && z < 0.14f -> VisemeCode.AA
          e > 0.42f && z < 0.16f -> VisemeCode.O
          e > 0.30f && z >= 0.16f -> VisemeCode.E
          e > 0.18f -> VisemeCode.I
          else -> VisemeCode.PP
        }
      }

      // Modulate viseme openness by real audio RMS energy!
      val amp = (0.35f + 0.65f * e).coerceIn(0f, 1f)
      val weights = when (code) {
        VisemeCode.SIL -> VisemeWeights(sil = 1f)
        VisemeCode.AA -> VisemeWeights(sil = 1f - amp, aa = amp)
        VisemeCode.E -> VisemeWeights(sil = 1f - amp, E = amp)
        VisemeCode.I -> VisemeWeights(sil = 1f - amp, I = amp)
        VisemeCode.O -> VisemeWeights(sil = 1f - amp, O = amp)
        VisemeCode.U -> VisemeWeights(sil = 1f - amp, U = amp)
        VisemeCode.FF -> VisemeWeights(sil = 1f - amp * 0.85f, FF = amp * 0.85f)
        VisemeCode.PP -> VisemeWeights(sil = 0.2f, PP = 0.8f)
      }
      frames.add(weights)
    }

    // Ensure final frame closes mouth cleanly
    if (frames.isNotEmpty()) {
      frames[frames.lastIndex] = VisemeWeights(sil = 1f)
    }

    return LipSyncTimeline(
      hopMs = hopMs,
      frames = frames,
      totalDurationMs = pcm.durationMs,
    )
  }

  private fun tokenizePtBr(text: String): List<PhonemeToken> {
    val clean = text.lowercase()
    val tokens = ArrayList<PhonemeToken>(clean.length)
    var i = 0
    while (i < clean.length) {
      val ch = clean[i]
      val next = clean.getOrNull(i + 1)
      when {
        ch in "aáàâã" -> tokens.add(PhonemeToken(VisemeCode.AA, 1.5f))
        ch in "eéê" -> {
          val isWordEnd = next == null || !next.isLetter()
          tokens.add(PhonemeToken(if (isWordEnd) VisemeCode.I else VisemeCode.E, 1.35f))
        }
        ch in "iíy" -> tokens.add(PhonemeToken(VisemeCode.I, 1.25f))
        ch in "oóôõ" -> tokens.add(PhonemeToken(VisemeCode.O, 1.4f))
        ch in "uúü" -> tokens.add(PhonemeToken(VisemeCode.U, 1.3f))
        ch in "fv" -> tokens.add(PhonemeToken(VisemeCode.FF, 0.85f))
        ch in "pbm" -> tokens.add(PhonemeToken(VisemeCode.PP, 0.85f))
        ch == 'l' && (next == null || !next.isLetter()) -> {
          // Brazilian Portuguese vocalized final L ("Brasil" -> Brasiu)
          tokens.add(PhonemeToken(VisemeCode.U, 1.0f))
        }
        ch in "szçxj" -> tokens.add(PhonemeToken(VisemeCode.I, 0.7f))
        ch in "tdnrckgq" -> tokens.add(PhonemeToken(VisemeCode.E, 0.55f))
        ch in ",;:" -> tokens.add(PhonemeToken(VisemeCode.SIL, 1.4f))
        ch in ".!?" -> tokens.add(PhonemeToken(VisemeCode.SIL, 2.2f))
        ch == ' ' -> tokens.add(PhonemeToken(VisemeCode.SIL, 0.35f))
      }
      i++
    }
    return tokens
  }

  // Fallback viseme estimation from plain character when Android TTS falls back to speak()
  fun visemeForCharacter(ch: Char): VisemeWeights {
    return when (ch.lowercaseChar()) {
      'a', 'á', 'à', 'â', 'ã' -> VisemeWeights(sil = 0.1f, aa = 0.9f)
      'e', 'é', 'ê' -> VisemeWeights(sil = 0.15f, E = 0.85f)
      'i', 'í', 'y' -> VisemeWeights(sil = 0.2f, I = 0.8f)
      'o', 'ó', 'ô', 'õ' -> VisemeWeights(sil = 0.15f, O = 0.85f)
      'u', 'ú', 'ü' -> VisemeWeights(sil = 0.2f, U = 0.8f)
      'f', 'v' -> VisemeWeights(sil = 0.25f, FF = 0.75f)
      'p', 'b', 'm' -> VisemeWeights(sil = 0.2f, PP = 0.8f)
      ' ', '.', ',', '!', '?' -> VisemeWeights(sil = 1f)
      else -> VisemeWeights(sil = 0.45f, E = 0.35f, aa = 0.2f)
    }
  }
}
