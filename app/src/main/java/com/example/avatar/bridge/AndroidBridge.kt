package com.example.avatar.bridge

import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.example.domain.model.AssistantState
import com.example.domain.model.TavusVideoFitMode
import com.example.ui.AvatarJsCommand
import java.util.concurrent.atomic.AtomicBoolean

interface AndroidBridgeListener {
  fun onAvatarReady()
  fun onStateAcknowledged(state: AssistantState)
  fun onSessionJoined(conversationId: String)
  fun onSessionLeft()
  fun onReplicaTrackReady(width: Int, height: Int)
  fun onTavusSpeakingChanged(role: String, isSpeaking: Boolean)
  fun onTavusUtterance(role: String, text: String, isFinal: Boolean)
  fun onFpsUpdate(fps: Int)
  fun onBridgeError(message: String)
}

/**
 * Ponte bidirecional `AndroidBridge` registrada via `@JavascriptInterface` no WebView
 * (`webView.addJavascriptInterface(bridge, "AndroidBridge")`) para comunicação entre
 * o Android Kotlin e o palco WebRTC/Daily da Tavus.
 *
 * Por segurança, nenhuma chave de API (Tavus ou OpenRouter) trafega por esta ponte.
 */
class AndroidBridge(
  private val listener: AndroidBridgeListener,
  private val dispatcher: (String) -> Unit,
) {
  private var attachedWebView: WebView? = null
  private val isEngineReady = AtomicBoolean(false)

  @Volatile private var latestState: AssistantState = AssistantState.IDLE
  @Volatile private var latestVolume: Float = 0.9f
  @Volatile private var latestMicMuted: Boolean = false
  @Volatile private var latestFitMode: TavusVideoFitMode = TavusVideoFitMode.CONTAIN
  @Volatile private var pendingRoomJoin: PendingRoomJoin? = null
  @Volatile private var acknowledgedState: AssistantState? = null

  private data class PendingRoomJoin(
    val conversationUrl: String,
    val conversationId: String,
    val pipelineMode: String,
  )

  constructor(
    webView: WebView,
    listener: AndroidBridgeListener,
  ) : this(
    listener = listener,
    dispatcher = { script ->
      webView.post { webView.evaluateJavascript(script, null) }
    },
  ) {
    attachedWebView = webView
  }

  fun attachTo(webView: WebView) {
    attachedWebView = webView
    webView.addJavascriptInterface(this, BRIDGE_NAME)
  }

  fun detach() {
    attachedWebView?.removeJavascriptInterface(BRIDGE_NAME)
    attachedWebView = null
    isEngineReady.set(false)
  }

  fun isReady(): Boolean = isEngineReady.get()

  fun getAcknowledgedState(): AssistantState? = acknowledgedState

  // --- Android Kotlin -> Tavus WebRTC Stage (JS) ---

  fun dispatch(command: AvatarJsCommand) {
    when (command) {
      is AvatarJsCommand.SetState -> sendState(command.state)
      is AvatarJsCommand.JoinTavusRoom -> joinTavusRoom(
        conversationUrl = command.conversationUrl,
        conversationId = command.conversationId,
        pipelineMode = command.pipelineMode,
      )
      AvatarJsCommand.LeaveTavusRoom -> leaveTavusRoom()
      is AvatarJsCommand.SendTavusRespond -> sendTavusRespond(command.text)
      is AvatarJsCommand.SendTavusEcho -> sendTavusEcho(command.text)
      AvatarJsCommand.SendTavusInterrupt -> sendTavusInterrupt()
      is AvatarJsCommand.SetMicMuted -> setMicMuted(command.muted)
      is AvatarJsCommand.SetVolume -> setVolume(command.volume)
      is AvatarJsCommand.SetVideoFit -> setVideoFit(command.mode)
    }
  }

  fun sendState(state: AssistantState) {
    latestState = state
    if (!isEngineReady.get()) return
    val quoted = quoteJsString(state.jsName)
    dispatcher("window.TavusStage && window.TavusStage.setState($quoted);")
  }

  fun sendStateByName(rawState: String) {
    sendState(parseAssistantState(rawState))
  }

  fun joinTavusRoom(
    conversationUrl: String,
    conversationId: String,
    pipelineMode: String,
  ) {
    pendingRoomJoin = PendingRoomJoin(conversationUrl, conversationId, pipelineMode)
    if (!isEngineReady.get()) return
    val qUrl = quoteJsString(conversationUrl)
    val qId = quoteJsString(conversationId)
    val qMode = quoteJsString(pipelineMode)
    dispatcher("window.TavusStage && window.TavusStage.joinRoom($qUrl, $qId, $qMode);")
  }

  fun leaveTavusRoom() {
    pendingRoomJoin = null
    if (!isEngineReady.get()) return
    dispatcher("window.TavusStage && window.TavusStage.leaveRoom();")
  }

  fun sendTavusRespond(text: String) {
    if (!isEngineReady.get() || text.isBlank()) return
    val quoted = quoteJsString(text)
    dispatcher("window.TavusStage && window.TavusStage.sendRespond($quoted);")
  }

  fun sendTavusEcho(text: String) {
    if (!isEngineReady.get() || text.isBlank()) return
    val quoted = quoteJsString(text)
    dispatcher("window.TavusStage && window.TavusStage.sendEcho($quoted);")
  }

  fun sendTavusInterrupt() {
    if (!isEngineReady.get()) return
    dispatcher("window.TavusStage && window.TavusStage.sendInterrupt();")
  }

  fun setMicMuted(muted: Boolean) {
    latestMicMuted = muted
    if (!isEngineReady.get()) return
    dispatcher("window.TavusStage && window.TavusStage.setMicMuted($muted);")
  }

  fun setVolume(volume: Float) {
    val clamped = volume.coerceIn(0f, 1f)
    latestVolume = clamped
    if (!isEngineReady.get()) return
    dispatcher("window.TavusStage && window.TavusStage.setVolume($clamped);")
  }

  fun setVideoFit(mode: TavusVideoFitMode) {
    latestFitMode = mode
    if (!isEngineReady.get()) return
    val quoted = quoteJsString(mode.jsName)
    dispatcher("window.TavusStage && window.TavusStage.setVideoFit($quoted);")
  }

  // --- Tavus WebRTC Stage (JS) -> Android Kotlin (@JavascriptInterface) ---

  @JavascriptInterface
  fun getInitialStateJson(): String {
    return """{"state":${quoteJsString(latestState.jsName)},"volume":$latestVolume,"micMuted":$latestMicMuted,"videoFit":${quoteJsString(latestFitMode.jsName)}}"""
  }

  @JavascriptInterface
  fun onAvatarReady() {
    isEngineReady.set(true)
    setVolume(latestVolume)
    setMicMuted(latestMicMuted)
    setVideoFit(latestFitMode)
    sendState(latestState)
    pendingRoomJoin?.let { joinTavusRoom(it.conversationUrl, it.conversationId, it.pipelineMode) }
    dispatchToUi { listener.onAvatarReady() }
  }

  @JavascriptInterface
  fun onStateChange(stateName: String) {
    val parsed = parseAssistantState(stateName)
    acknowledgedState = parsed
    dispatchToUi {
      listener.onStateAcknowledged(parsed)
      if (parsed == AssistantState.ERROR) {
        listener.onBridgeError(
          "Não foi possível carregar o reprodutor WebRTC da Tavus. Verifique sua conexão e toque em Tentar novamente."
        )
      }
    }
  }

  @JavascriptInterface
  fun onStateAcknowledged(stateName: String) {
    val parsed = parseAssistantState(stateName)
    acknowledgedState = parsed
    dispatchToUi { listener.onStateAcknowledged(parsed) }
  }

  @JavascriptInterface
  fun onSessionJoined(conversationId: String) {
    dispatchToUi { listener.onSessionJoined(conversationId) }
  }

  @JavascriptInterface
  fun onSessionLeft() {
    pendingRoomJoin = null
    dispatchToUi { listener.onSessionLeft() }
  }

  @JavascriptInterface
  fun onReplicaTrackReady(width: Int, height: Int) {
    dispatchToUi { listener.onReplicaTrackReady(width, height) }
  }

  @JavascriptInterface
  fun onTavusSpeakingChanged(role: String, isSpeaking: Boolean) {
    dispatchToUi { listener.onTavusSpeakingChanged(role, isSpeaking) }
  }

  @JavascriptInterface
  fun onTavusUtterance(role: String, text: String, isFinal: Boolean) {
    dispatchToUi { listener.onTavusUtterance(role, text, isFinal) }
  }

  @JavascriptInterface
  fun onFpsUpdate(fps: Int) {
    dispatchToUi { listener.onFpsUpdate(fps) }
  }

  @JavascriptInterface
  fun onError(message: String) {
    dispatchToUi { listener.onBridgeError(message) }
  }

  private fun dispatchToUi(block: () -> Unit) {
    val wv = attachedWebView
    if (wv != null) {
      wv.post(block)
    } else {
      block()
    }
  }

  companion object {
    const val BRIDGE_NAME = "AndroidBridge"

    fun parseAssistantState(raw: String): AssistantState {
      return when (raw.trim().lowercase()) {
        "speaking", "falando" -> AssistantState.SPEAKING
        "thinking", "pensando" -> AssistantState.THINKING
        "listening", "escutando" -> AssistantState.LISTENING
        "error", "erro" -> AssistantState.ERROR
        else -> AssistantState.IDLE
      }
    }

    fun quoteJsString(value: String): String {
      val sb = StringBuilder(value.length + 2)
      sb.append('"')
      for (ch in value) {
        when (ch) {
          '"' -> sb.append("\\\"")
          '\\' -> sb.append("\\\\")
          '\n' -> sb.append("\\n")
          '\r' -> sb.append("\\r")
          '\t' -> sb.append("\\t")
          '\b' -> sb.append("\\b")
          '\u000C' -> sb.append("\\f")
          '<' -> sb.append("\\u003c")
          '>' -> sb.append("\\u003e")
          '&' -> sb.append("\\u0026")
          else -> sb.append(ch)
        }
      }
      sb.append('"')
      return sb.toString()
    }
  }
}
