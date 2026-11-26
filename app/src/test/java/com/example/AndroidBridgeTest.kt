package com.example

import com.example.avatar.bridge.AndroidBridge
import com.example.avatar.bridge.AndroidBridgeListener
import com.example.domain.model.AssistantState
import com.example.domain.model.TavusVideoFitMode
import com.example.ui.AvatarJsCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidBridgeTest {
  @Test
  fun buffersPreReadyTavusCommandsAndFlushesOnAvatarReady() {
    val dispatchedScripts = mutableListOf<String>()
    var readyCalled = false
    var ackState: AssistantState? = null
    var joinedId: String? = null
    var leftCalled = false
    var trackDims: Pair<Int, Int>? = null
    var speakingEvent: Pair<String, Boolean>? = null
    var utteranceEvent: Triple<String, String, Boolean>? = null

    val bridge = AndroidBridge(
      listener = object : AndroidBridgeListener {
        override fun onAvatarReady() { readyCalled = true }
        override fun onStateAcknowledged(state: AssistantState) { ackState = state }
        override fun onSessionJoined(conversationId: String) { joinedId = conversationId }
        override fun onSessionLeft() { leftCalled = true }
        override fun onReplicaTrackReady(width: Int, height: Int) { trackDims = width to height }
        override fun onTavusSpeakingChanged(role: String, isSpeaking: Boolean) {
          speakingEvent = role to isSpeaking
        }
        override fun onTavusUtterance(role: String, text: String, isFinal: Boolean) {
          utteranceEvent = Triple(role, text, isFinal)
        }
        override fun onFpsUpdate(fps: Int) {}
        override fun onBridgeError(message: String) {}
      },
      dispatcher = { script -> dispatchedScripts.add(script) },
    )

    bridge.sendStateByName("pensando")
    bridge.setVolume(0.75f)
    bridge.setMicMuted(true)
    bridge.setVideoFit(TavusVideoFitMode.COVER)
    bridge.joinTavusRoom("https://tavus.daily.co/room-1", "conv-123", "full")

    assertFalse(bridge.isReady())
    assertTrue(dispatchedScripts.isEmpty())

    val bootJson = bridge.getInitialStateJson()
    assertTrue(bootJson.contains("\"state\":\"thinking\""))
    assertTrue(bootJson.contains("\"volume\":0.75"))
    assertTrue(bootJson.contains("\"micMuted\":true"))
    assertTrue(bootJson.contains("\"videoFit\":\"cover\""))

    bridge.onAvatarReady()
    assertTrue(bridge.isReady())
    assertTrue(readyCalled)
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.setState(\"thinking\")") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.setVolume(0.75)") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.setMicMuted(true)") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.setVideoFit(\"cover\")") })
    assertTrue(dispatchedScripts.any {
      it.contains("TavusStage.joinRoom(\"https://tavus.daily.co/room-1\", \"conv-123\", \"full\")")
    })

    dispatchedScripts.clear()
    bridge.dispatch(AvatarJsCommand.SetState(AssistantState.SPEAKING))
    bridge.dispatch(AvatarJsCommand.SendTavusRespond("Olá, tudo bem?"))
    bridge.dispatch(AvatarJsCommand.SendTavusEcho("Resposta OpenRouter"))
    bridge.dispatch(AvatarJsCommand.SendTavusInterrupt)
    bridge.dispatch(AvatarJsCommand.SetMicMuted(false))
    bridge.dispatch(AvatarJsCommand.LeaveTavusRoom)

    assertTrue(dispatchedScripts.any { it.contains("TavusStage.setState(\"speaking\")") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.sendRespond(\"Olá, tudo bem?\")") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.sendEcho(\"Resposta OpenRouter\")") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.sendInterrupt()") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.setMicMuted(false)") })
    assertTrue(dispatchedScripts.any { it.contains("TavusStage.leaveRoom()") })

    bridge.onStateAcknowledged("falando")
    bridge.onSessionJoined("conv-123")
    bridge.onReplicaTrackReady(1280, 720)
    bridge.onTavusSpeakingChanged("replica", true)
    bridge.onTavusUtterance("user", "Oi Clara", true)
    bridge.onSessionLeft()

    assertEquals(AssistantState.SPEAKING, ackState)
    assertEquals("conv-123", joinedId)
    assertEquals(1280 to 720, trackDims)
    assertEquals("replica" to true, speakingEvent)
    assertEquals(Triple("user", "Oi Clara", true), utteranceEvent)
    assertTrue(leftCalled)
  }

  @Test
  fun onStateChange_error_triggersFriendlyBridgeError() {
    var ackState: AssistantState? = null
    var errorMsg: String? = null
    val bridge = AndroidBridge(
      listener = object : AndroidBridgeListener {
        override fun onAvatarReady() {}
        override fun onStateAcknowledged(state: AssistantState) { ackState = state }
        override fun onSessionJoined(conversationId: String) {}
        override fun onSessionLeft() {}
        override fun onReplicaTrackReady(width: Int, height: Int) {}
        override fun onTavusSpeakingChanged(role: String, isSpeaking: Boolean) {}
        override fun onTavusUtterance(role: String, text: String, isFinal: Boolean) {}
        override fun onFpsUpdate(fps: Int) {}
        override fun onBridgeError(message: String) { errorMsg = message }
      },
      dispatcher = {},
    )

    bridge.onStateChange("error")
    assertEquals(AssistantState.ERROR, ackState)
    assertTrue(errorMsg?.contains("WebRTC") == true)
  }

  @Test
  fun parseAssistantState_supportsPortugueseAndEnglish() {
    assertEquals(AssistantState.SPEAKING, AndroidBridge.parseAssistantState("falando"))
    assertEquals(AssistantState.SPEAKING, AndroidBridge.parseAssistantState("speaking"))
    assertEquals(AssistantState.THINKING, AndroidBridge.parseAssistantState("pensando"))
    assertEquals(AssistantState.THINKING, AndroidBridge.parseAssistantState("thinking"))
    assertEquals(AssistantState.LISTENING, AndroidBridge.parseAssistantState("escutando"))
    assertEquals(AssistantState.ERROR, AndroidBridge.parseAssistantState("erro"))
    assertEquals(AssistantState.IDLE, AndroidBridge.parseAssistantState("aguardando"))
  }
}
