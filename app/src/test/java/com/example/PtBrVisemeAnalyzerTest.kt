package com.example

import com.example.voice.lipsync.PtBrVisemeAnalyzer
import com.example.voice.lipsync.WavPcmData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

class PtBrVisemeAnalyzerTest {
  @Test
  fun parseWavAndBuildTimeline_detectsSpeechAndClosesMouthAtEnd() {
    val sampleRate = 16000
    val durationSec = 1
    val totalSamples = sampleRate * durationSec
    val pcmBytes = ByteArray(totalSamples * 2)
    val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

    // First 0.7s voiced sine wave, last 0.3s silence
    for (i in 0 until totalSamples) {
      val v = if (i < (sampleRate * 7) / 10) {
        (sin(2.0 * Math.PI * 220.0 * i / sampleRate) * 14000.0).toInt().toShort()
      } else {
        0.toShort()
      }
      bb.putShort(v)
    }

    val wav = buildWav(pcmBytes, sampleRate)
    val parsed = PtBrVisemeAnalyzer.parseWavFileBytes(wav)
    assertNotNull(parsed)
    assertEquals(16000, parsed!!.sampleRate)

    val timeline = PtBrVisemeAnalyzer.buildTimeline(parsed, "Olá, tudo bem?", hopMs = 20)
    assertTrue(timeline.frames.isNotEmpty())

    // During voiced window (0..650ms) active speech frames open the mouth (sil < 0.5)
    val voicedFrames = (20L..640L step 20L).map { timeline.sampleAt(it) }
    assertTrue(voicedFrames.any { it.sil < 0.5f && (it.aa > 0.3f || it.O > 0.3f || it.E > 0.3f) })

    // During trailing silence (~900ms) mouth should be closed (sil == 1.0)
    val silentFrame = timeline.sampleAt(900)
    assertEquals(1f, silentFrame.sil, 0.01f)
  }

  @Test
  fun parseRawPcm16_handlesAmplitudeFallbackWithoutText() {
    val samples = ShortArray(1600) { i ->
      (sin(2.0 * Math.PI * 180.0 * i / 16000.0) * 12000.0).toInt().toShort()
    }
    val timeline = PtBrVisemeAnalyzer.buildTimeline(
      WavPcmData(sampleRate = 16000, channels = 1, samples = samples),
      textHint = null,
      hopMs = 20,
    )
    assertTrue(timeline.frames.size >= 4)
    assertTrue(timeline.frames.first().sil < 1f)
    assertEquals(1f, timeline.frames.last().sil, 0.01f)
  }

  private fun buildWav(pcmData: ByteArray, sampleRate: Int): ByteArray {
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
      put("RIFF".toByteArray(Charsets.US_ASCII))
      putInt(pcmData.size + 36)
      put("WAVE".toByteArray(Charsets.US_ASCII))
      put("fmt ".toByteArray(Charsets.US_ASCII))
      putInt(16)
      putShort(1)
      putShort(1)
      putInt(sampleRate)
      putInt(sampleRate * 2)
      putShort(2)
      putShort(16)
      put("data".toByteArray(Charsets.US_ASCII))
      putInt(pcmData.size)
    }.array()
    return header + pcmData
  }
}
