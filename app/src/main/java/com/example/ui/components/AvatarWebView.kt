package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import com.example.avatar.bridge.AndroidBridge
import com.example.avatar.bridge.AndroidBridgeListener
import com.example.domain.model.AssistantState
import com.example.ui.AvatarJsCommand
import kotlinx.coroutines.flow.SharedFlow

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AvatarWebView(
  commands: SharedFlow<AvatarJsCommand>,
  isReady: Boolean,
  onAvatarReady: () -> Unit,
  onFpsUpdate: (Int) -> Unit,
  onSessionJoined: (String) -> Unit,
  onSessionLeft: () -> Unit,
  onReplicaTrackReady: (Int, Int) -> Unit,
  onTavusSpeakingChanged: (String, Boolean) -> Unit,
  onTavusUtterance: (String, String, Boolean) -> Unit,
  onError: (String) -> Unit,
  onStateAcknowledged: (AssistantState) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current

  var webRtcFailed by remember { mutableStateOf(false) }

  val bridgeListener = remember {
    object : AndroidBridgeListener {
      override fun onAvatarReady() {
        webRtcFailed = false
        onAvatarReady()
      }
      override fun onStateAcknowledged(state: AssistantState) {
        if (state == AssistantState.ERROR && !isReady) {
          webRtcFailed = true
        }
        onStateAcknowledged(state)
      }
      override fun onSessionJoined(conversationId: String) = onSessionJoined(conversationId)
      override fun onSessionLeft() = onSessionLeft()
      override fun onReplicaTrackReady(width: Int, height: Int) = onReplicaTrackReady(width, height)
      override fun onTavusSpeakingChanged(role: String, isSpeaking: Boolean) =
        onTavusSpeakingChanged(role, isSpeaking)
      override fun onTavusUtterance(role: String, text: String, isFinal: Boolean) =
        onTavusUtterance(role, text, isFinal)
      override fun onFpsUpdate(fps: Int) = onFpsUpdate(fps)
      override fun onBridgeError(message: String) {
        if (!isReady) webRtcFailed = true
        onError(message)
      }
    }
  }

  val webViewAndBridge = remember {
    val assetLoader = WebViewAssetLoader.Builder()
      .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
      .build()

    val webView = WebView(context).apply {
      setBackgroundColor(Color.TRANSPARENT)
      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        cacheMode = WebSettings.LOAD_DEFAULT
        allowFileAccess = false
        allowContentAccess = false
      }
      webChromeClient = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) {
          val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
          ) == PackageManager.PERMISSION_GRANTED
          val audioOnly = request.resources.filter {
            it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
          }.toTypedArray()
          if (hasMic && audioOnly.isNotEmpty()) {
            request.grant(audioOnly)
          } else {
            request.deny()
          }
        }
      }
      webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
          view: WebView,
          request: WebResourceRequest,
        ): WebResourceResponse? {
          return assetLoader.shouldInterceptRequest(request.url)
        }
      }
    }

    val androidBridge = AndroidBridge(webView, bridgeListener)
    webView.addJavascriptInterface(androidBridge, AndroidBridge.BRIDGE_NAME)
    webView.loadUrl("https://appassets.androidplatform.net/assets/avatar/index.html")
    webView to androidBridge
  }

  val webView = webViewAndBridge.first
  val bridge = webViewAndBridge.second

  LaunchedEffect(commands, bridge) {
    commands.collect { cmd ->
      bridge.dispatch(cmd)
    }
  }

  DisposableEffect(webView, bridge) {
    onDispose {
      bridge.detach()
      webView.destroy()
    }
  }

  Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
    AndroidView(
      factory = { webView },
      modifier = Modifier.fillMaxSize(),
    )

    AnimatedVisibility(
      visible = !isReady && !webRtcFailed,
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(24.dp),
      ) {
        CircularProgressIndicator(
          modifier = Modifier.size(36.dp),
          color = MaterialTheme.colorScheme.primary,
          strokeWidth = 3.dp,
        )
        Text(
          text = "Inicializando palco WebRTC Tavus…",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    AnimatedVisibility(
      visible = webRtcFailed,
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
        tonalElevation = 6.dp,
        modifier = Modifier.padding(24.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.padding(20.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(32.dp),
          )
          Text(
            text = "Palco WebRTC Tavus indisponível",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "O reprodutor WebRTC falhou ao carregar. Verifique a conexão e tente novamente.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
          FilledTonalButton(
            onClick = {
              webRtcFailed = false
              webView.reload()
            },
            modifier = Modifier.testTag("retry_webgl_button"),
          ) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = " Tentar novamente")
          }
        }
      }
    }
  }
}
