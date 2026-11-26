const videoEl = document.getElementById('tavus-video');
const audioEl = document.getElementById('tavus-audio');

let callObject = null;
let activeConversationId = '';
let activePipelineMode = 'full';
let currentState = 'idle';
let currentVolume = 0.9;
let currentMicMuted = false;
let currentFitMode = 'contain';
let fpsHandle = null;

function notifyBridge(fn, ...args) {
  try {
    if (window.AndroidBridge && typeof window.AndroidBridge[fn] === 'function') {
      window.AndroidBridge[fn](...args);
    }
  } catch (err) {
    console.warn('AndroidBridge error:', err);
  }
}

function attachMediaTrack(kind, track) {
  if (!track) return;
  if (kind === 'video') {
    const stream = new MediaStream([track]);
    videoEl.srcObject = stream;
    videoEl.style.objectFit = currentFitMode;
    videoEl.play().catch(() => {});
    videoEl.onloadedmetadata = () => {
      videoEl.classList.add('visible');
      notifyBridge(
        'onReplicaTrackReady',
        videoEl.videoWidth || 0,
        videoEl.videoHeight || 0
      );
      startVideoFpsMonitor();
    };
  } else if (kind === 'audio') {
    const stream = new MediaStream([track]);
    audioEl.srcObject = stream;
    audioEl.volume = currentVolume;
    audioEl.play().catch(() => {});
  }
}

function clearMediaTracks() {
  stopVideoFpsMonitor();
  videoEl.classList.remove('visible');
  if (videoEl.srcObject) {
    videoEl.srcObject = null;
  }
  if (audioEl.srcObject) {
    audioEl.srcObject = null;
  }
}

function startVideoFpsMonitor() {
  stopVideoFpsMonitor();
  if (typeof videoEl.requestVideoFrameCallback === 'function') {
    let frames = 0;
    let lastReport = performance.now();
    const tick = (now) => {
      frames++;
      const elapsed = now - lastReport;
      if (elapsed >= 1000) {
        notifyBridge('onFpsUpdate', Math.round((frames * 1000) / elapsed));
        frames = 0;
        lastReport = now;
      }
      fpsHandle = videoEl.requestVideoFrameCallback(tick);
    };
    fpsHandle = videoEl.requestVideoFrameCallback(tick);
  } else {
    let lastTotal = 0;
    let lastTime = performance.now();
    fpsHandle = setInterval(() => {
      if (typeof videoEl.getVideoPlaybackQuality === 'function') {
        const q = videoEl.getVideoPlaybackQuality();
        const now = performance.now();
        const deltaFrames = q.totalVideoFrames - lastTotal;
        const deltaSec = (now - lastTime) / 1000;
        if (deltaSec > 0 && deltaFrames >= 0) {
          notifyBridge('onFpsUpdate', Math.round(deltaFrames / deltaSec));
        }
        lastTotal = q.totalVideoFrames;
        lastTime = now;
      }
    }, 1000);
  }
}

function stopVideoFpsMonitor() {
  if (!fpsHandle) return;
  if (typeof videoEl.cancelVideoFrameCallback === 'function' && typeof fpsHandle === 'number') {
    try { videoEl.cancelVideoFrameCallback(fpsHandle); } catch (_) {}
  }
  clearInterval(fpsHandle);
  fpsHandle = null;
}

function handleAppMessage(event) {
  const data = event && event.data;
  if (!data || typeof data !== 'object') return;
  const eventType = data.event_type || '';
  const props = data.properties || {};

  if (eventType === 'conversation.started_speaking') {
    const role = String(props.role || 'pal').toLowerCase();
    notifyBridge('onTavusSpeakingChanged', role, true);
  } else if (eventType === 'conversation.stopped_speaking') {
    const role = String(props.role || 'pal').toLowerCase();
    notifyBridge('onTavusSpeakingChanged', role, false);
  } else if (eventType === 'conversation.utterance') {
    const role = String(props.role || 'pal').toLowerCase();
    const text = String(props.text || '');
    if (text) notifyBridge('onTavusUtterance', role, text, true);
  } else if (eventType === 'conversation.utterance.streaming') {
    const role = String(props.role || 'pal').toLowerCase();
    const text = String(props.text || '');
    if (text) notifyBridge('onTavusUtterance', role, text, false);
  }
}

async function leaveRoomInternal() {
  clearMediaTracks();
  if (callObject) {
    try {
      await callObject.leave();
    } catch (_) {}
    try {
      await callObject.destroy();
    } catch (_) {}
    callObject = null;
  }
  activeConversationId = '';
}

window.TavusStage = {
  async joinRoom(conversationUrl, conversationId, pipelineMode) {
    if (!window.DailyIframe || typeof window.DailyIframe.createCallObject !== 'function') {
      notifyBridge('onStateChange', 'error');
      notifyBridge('onError', 'SDK Daily WebRTC não carregou. Verifique sua conexão com a internet.');
      return;
    }
    await leaveRoomInternal();

    activeConversationId = conversationId || '';
    activePipelineMode = pipelineMode || 'full';

    try {
      callObject = window.DailyIframe.createCallObject({
        audioSource: activePipelineMode === 'full',
        videoSource: false
      });

      callObject.on('joined-meeting', () => {
        if (activePipelineMode === 'full') {
          try { callObject.setLocalAudio(!currentMicMuted); } catch (_) {}
        }
        notifyBridge('onSessionJoined', activeConversationId);
      });

      callObject.on('left-meeting', () => {
        clearMediaTracks();
        notifyBridge('onSessionLeft');
      });

      callObject.on('track-started', (ev) => {
        if (!ev || !ev.participant || ev.participant.local) return;
        attachMediaTrack(ev.track.kind, ev.track);
      });

      callObject.on('track-stopped', (ev) => {
        if (!ev || !ev.participant || ev.participant.local) return;
        if (ev.track && ev.track.kind === 'video') {
          videoEl.classList.remove('visible');
        }
      });

      callObject.on('app-message', handleAppMessage);

      callObject.on('error', (ev) => {
        const msg = (ev && (ev.errorMsg || ev.message)) || 'Falha na transmissão WebRTC da Tavus.';
        notifyBridge('onError', msg);
        notifyBridge('onStateChange', 'error');
      });

      await callObject.join({ url: conversationUrl });
    } catch (err) {
      notifyBridge('onError', 'Erro ao conectar sala Tavus: ' + (err?.message || 'desconhecido'));
      notifyBridge('onStateChange', 'error');
    }
  },

  async leaveRoom() {
    await leaveRoomInternal();
    notifyBridge('onSessionLeft');
  },

  sendRespond(text) {
    if (!callObject || !text) return;
    callObject.sendAppMessage(
      {
        message_type: 'conversation',
        event_type: 'conversation.respond',
        conversation_id: activeConversationId,
        properties: { text: String(text) }
      },
      '*'
    );
  },

  sendEcho(text) {
    if (!callObject || !text) return;
    callObject.sendAppMessage(
      {
        message_type: 'conversation',
        event_type: 'conversation.echo',
        conversation_id: activeConversationId,
        properties: {
          modality: 'text',
          text: String(text),
          done: true
        }
      },
      '*'
    );
  },

  sendInterrupt() {
    if (!callObject) return;
    callObject.sendAppMessage(
      {
        message_type: 'conversation',
        event_type: 'conversation.interrupt',
        conversation_id: activeConversationId
      },
      '*'
    );
  },

  setMicMuted(muted) {
    currentMicMuted = Boolean(muted);
    if (callObject && activePipelineMode === 'full') {
      try { callObject.setLocalAudio(!currentMicMuted); } catch (_) {}
    }
  },

  setVolume(vol) {
    currentVolume = Math.max(0, Math.min(1, Number(vol) || 0.9));
    audioEl.volume = currentVolume;
  },

  setVideoFit(fitMode) {
    currentFitMode = fitMode === 'cover' ? 'cover' : 'contain';
    videoEl.style.objectFit = currentFitMode;
  },

  setState(stateName) {
    currentState = stateName || 'idle';
    notifyBridge('onStateAcknowledged', currentState);
  }
};

try {
  if (window.AndroidBridge && typeof window.AndroidBridge.getInitialStateJson === 'function') {
    const init = JSON.parse(window.AndroidBridge.getInitialStateJson());
    if (init.state) currentState = init.state;
    if (typeof init.volume === 'number') currentVolume = init.volume;
    if (typeof init.micMuted === 'boolean') currentMicMuted = init.micMuted;
    if (init.videoFit) currentFitMode = init.videoFit;
  }
} catch (err) {
  console.warn('Initial state parse error:', err);
}

notifyBridge('onAvatarReady');
notifyBridge('onStateAcknowledged', currentState);
