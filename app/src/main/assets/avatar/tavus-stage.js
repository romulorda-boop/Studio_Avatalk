import { Anime2DAvatarEngine } from './avatar-2d.js';

const canvas2d = document.getElementById('avatar-2d-canvas');
const canvas3d = document.getElementById('avatar-3d-canvas');
const videoEl = document.getElementById('tavus-video');
const audioEl = document.getElementById('tavus-audio');

let callObject = null;
let activeConversationId = '';
let activePipelineMode = 'full';
let currentState = 'idle';
let currentAvatarMode = '2d';
let currentQuality = 'economic';
let currentEmotion = 'neutral';
let currentVolume = 0.9;
let currentMicMuted = false;
let currentFitMode = 'contain';
let fpsHandle = null;
let lowFpsStreak = 0;

// Carregados estritamente sob demanda (zero desperdício de RAM/GPU no modo Econômico 2D)
let dailyScriptPromise = null;
let anime2dEngine = null;
let threeContext = null;

function notifyBridge(fn, ...args) {
  try {
    if (window.AndroidBridge && typeof window.AndroidBridge[fn] === 'function') {
      window.AndroidBridge[fn](...args);
    }
  } catch (err) {
    console.warn('AndroidBridge error:', err);
  }
}

function handleFpsReport(fps) {
  notifyBridge('onFpsUpdate', fps);
  // Redução automática de qualidade para proteger memória/bateria (ex: Moto G17 4 GB RAM)
  if (fps > 0 && fps < 18) {
    lowFpsStreak++;
    if (lowFpsStreak >= 4 && currentQuality !== 'economic') {
      const nextQuality = currentQuality === 'quality' ? 'balanced' : 'economic';
      window.TavusStage.setQuality(nextQuality);
      notifyBridge('onAutoQualityReduced', nextQuality);
      lowFpsStreak = 0;
    }
  } else {
    lowFpsStreak = 0;
  }
}

function setActiveLayer(layerName) {
  canvas2d.classList.toggle('active', layerName === '2d');
  canvas3d.classList.toggle('active', layerName === 'glb');
  videoEl.classList.toggle('active', layerName === 'tavus');
}

function stop2dEngine() {
  if (anime2dEngine) {
    anime2dEngine.stop();
    anime2dEngine = null;
  }
}

function dispose3dGlbEngine() {
  if (!threeContext) return;
  try {
    if (threeContext.rafId) cancelAnimationFrame(threeContext.rafId);
    if (threeContext.resizeObserver) threeContext.resizeObserver();
    if (threeContext.scene) {
      threeContext.scene.traverse((obj) => {
        if (obj.geometry) obj.geometry.dispose();
        if (obj.material) {
          const mats = Array.isArray(obj.material) ? obj.material : [obj.material];
          mats.forEach((m) => {
            if (m.map) m.map.dispose();
            m.dispose();
          });
        }
      });
    }
    if (threeContext.renderer) {
      threeContext.renderer.dispose();
    }
  } catch (_) {}
  threeContext = null;
}

function ensure2dEngineStarted() {
  dispose3dGlbEngine();
  setActiveLayer('2d');
  if (!anime2dEngine) {
    anime2dEngine = new Anime2DAvatarEngine(canvas2d, handleFpsReport);
  }
  anime2dEngine.setQuality(currentQuality);
  anime2dEngine.setState(currentState);
  anime2dEngine.setEmotion(currentEmotion);
  anime2dEngine.start();
}

function ensureDailyLoaded() {
  if (window.DailyIframe && typeof window.DailyIframe.createCallObject === 'function') {
    return Promise.resolve();
  }
  if (dailyScriptPromise) return dailyScriptPromise;
  dailyScriptPromise = new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = 'https://unpkg.com/@daily-co/daily-js';
    script.crossOrigin = 'anonymous';
    script.async = true;
    script.onload = () => resolve();
    script.onerror = () => {
      dailyScriptPromise = null;
      reject(new Error('Falha ao carregar SDK WebRTC Daily. Verifique a conexão com a internet.'));
    };
    document.head.appendChild(script);
  });
  return dailyScriptPromise;
}

function attachMediaTrack(kind, track) {
  if (!track) return;
  if (kind === 'video') {
    dispose3dGlbEngine();
    stop2dEngine();
    setActiveLayer('tavus');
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
  if (videoEl.srcObject) videoEl.srcObject = null;
  if (audioEl.srcObject) audioEl.srcObject = null;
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
        handleFpsReport(Math.round((frames * 1000) / elapsed));
        frames = 0;
        lastReport = now;
      }
      fpsHandle = videoEl.requestVideoFrameCallback(tick);
    };
    fpsHandle = videoEl.requestVideoFrameCallback(tick);
  }
}

function stopVideoFpsMonitor() {
  if (!fpsHandle) return;
  if (typeof videoEl.cancelVideoFrameCallback === 'function' && typeof fpsHandle === 'number') {
    try { videoEl.cancelVideoFrameCallback(fpsHandle); } catch (_) {}
  }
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
    try { await callObject.leave(); } catch (_) {}
    try { await callObject.destroy(); } catch (_) {}
    callObject = null;
  }
  activeConversationId = '';
  if (currentAvatarMode === '2d') {
    ensure2dEngineStarted();
  }
}

window.TavusStage = {
  setAvatarMode(mode) {
    const next = mode === '3d' ? '3d' : '2d';
    if (currentAvatarMode === next && ((next === '2d' && anime2dEngine) || next === '3d')) {
      return;
    }
    currentAvatarMode = next;
    if (next === '2d') {
      // Encerra sessão 3D/GLB se não houver vídeo Tavus ativo e inicia apenas o modo 2D
      dispose3dGlbEngine();
      if (!callObject) {
        ensure2dEngineStarted();
      }
    } else {
      // Para o loop 2D imediatamente para economizar RAM e CPU
      stop2dEngine();
      if (callObject) {
        setActiveLayer('tavus');
      } else if (threeContext) {
        setActiveLayer('glb');
      } else {
        setActiveLayer('none');
      }
    }
  },

  setQuality(qualityName) {
    currentQuality = ['economic', 'balanced', 'quality'].includes(qualityName) ? qualityName : 'economic';
    if (anime2dEngine) {
      anime2dEngine.setQuality(currentQuality);
    }
    if (threeContext && threeContext.renderer) {
      const dpr = currentQuality === 'quality' ? 1.5 : currentQuality === 'balanced' ? 1.25 : 1.0;
      threeContext.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, dpr));
      threeContext.targetFps = currentQuality === 'quality' ? 60 : currentQuality === 'balanced' ? 30 : 24;
    }
  },

  setEmotion(emotionName) {
    currentEmotion = emotionName || 'neutral';
    if (anime2dEngine) {
      anime2dEngine.setEmotion(currentEmotion);
    }
  },

  setVisemeWeights(weights) {
    if (anime2dEngine) {
      anime2dEngine.setVisemes(weights);
    }
    if (threeContext && threeContext.morphTargets) {
      for (const entry of threeContext.morphTargets) {
        const { mesh, dict } = entry;
        const setMorph = (names, val) => {
          for (const n of names) {
            if (dict[n] !== undefined) mesh.morphTargetInfluences[dict[n]] = val;
          }
        };
        const openVal = Math.min(1, (weights.aa || 0) * 0.9 + (weights.E || 0) * 0.55 + (weights.O || 0) * 0.7);
        setMorph(['viseme_sil'], weights.sil || 0);
        setMorph(['viseme_aa', 'jawOpen', 'mouthOpen'], openVal);
        setMorph(['viseme_E'], weights.E || 0);
        setMorph(['viseme_I'], weights.I || 0);
        setMorph(['viseme_O'], weights.O || 0);
        setMorph(['viseme_U', 'mouthPucker'], weights.U || 0);
        setMorph(['viseme_FF'], weights.FF || 0);
        setMorph(['viseme_PP', 'mouthClose'], weights.PP || 0);
      }
    }
  },

  async loadGlbModel(url) {
    const cleanUrl = (url || '').trim();
    dispose3dGlbEngine();
    if (!cleanUrl) {
      notifyBridge('onGlbStatusChanged', false, 'Nenhum modelo GLB configurado.');
      return;
    }
    if (currentAvatarMode !== '3d' || callObject) {
      return;
    }
    try {
      notifyBridge('onGlbStatusChanged', false, 'Carregando modelo 3D GLB sob demanda…');
      const THREE = await import('https://unpkg.com/three@0.170.0/build/three.module.js');
      const { GLTFLoader } = await import('https://unpkg.com/three@0.170.0/examples/jsm/loaders/GLTFLoader.js');

      setActiveLayer('glb');
      const renderer = new THREE.WebGLRenderer({ canvas: canvas3d, antialias: currentQuality !== 'economic', alpha: true, powerPreference: 'low-power' });
      const dpr = currentQuality === 'quality' ? 1.5 : currentQuality === 'balanced' ? 1.25 : 1.0;
      renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, dpr));
      renderer.setSize(canvas3d.clientWidth || window.innerWidth, canvas3d.clientHeight || window.innerHeight, false);

      const scene = new THREE.Scene();
      const camera = new THREE.PerspectiveCamera(32, (canvas3d.clientWidth || window.innerWidth) / (canvas3d.clientHeight || window.innerHeight), 0.1, 30);
      camera.position.set(0, 1.48, 2.2);

      scene.add(new THREE.HemisphereLight(0xfff4ea, 0x1e293b, 1.35));
      const key = new THREE.DirectionalLight(0xffffff, 1.6);
      key.position.set(1.4, 2.2, 2.4);
      scene.add(key);

      const loader = new GLTFLoader();
      const gltf = await loader.loadAsync(cleanUrl);
      const model = gltf.scene;
      scene.add(model);

      const morphTargets = [];
      model.traverse((obj) => {
        if (obj.isMesh && obj.morphTargetDictionary && obj.morphTargetInfluences) {
          morphTargets.push({ mesh: obj, dict: obj.morphTargetDictionary });
        }
      });

      const onResize = () => {
        const w = canvas3d.clientWidth || window.innerWidth;
        const h = canvas3d.clientHeight || window.innerHeight;
        renderer.setSize(w, h, false);
        camera.aspect = w / h;
        camera.updateProjectionMatrix();
      };
      window.addEventListener('resize', onResize);

      threeContext = {
        renderer,
        scene,
        camera,
        morphTargets,
        targetFps: currentQuality === 'quality' ? 60 : currentQuality === 'balanced' ? 30 : 24,
        rafId: null,
        resizeObserver: () => window.removeEventListener('resize', onResize),
      };

      let lastDraw = performance.now();
      let fpsFrames = 0;
      let fpsStart = lastDraw;
      const tick = (now) => {
        if (!threeContext) return;
        threeContext.rafId = requestAnimationFrame(tick);
        const minInterval = 1000 / threeContext.targetFps;
        if (now - lastDraw < minInterval * 0.92) return;
        lastDraw = now;
        model.rotation.y = Math.sin(now * 0.0007) * 0.05;
        renderer.render(scene, camera);
        fpsFrames++;
        if (now - fpsStart >= 1000) {
          handleFpsReport(Math.round((fpsFrames * 1000) / (now - fpsStart)));
          fpsFrames = 0;
          fpsStart = now;
        }
      };
      threeContext.rafId = requestAnimationFrame(tick);
      notifyBridge('onGlbStatusChanged', true, 'Modelo GLB 3D carregado com sucesso.');
    } catch (err) {
      dispose3dGlbEngine();
      setActiveLayer('none');
      notifyBridge('onGlbStatusChanged', false, 'Erro ao carregar GLB: ' + (err?.message || 'arquivo incompatível'));
    }
  },

  async joinRoom(conversationUrl, conversationId, pipelineMode) {
    try {
      await ensureDailyLoaded();
    } catch (err) {
      notifyBridge('onStateChange', 'error');
      notifyBridge('onError', err?.message || 'SDK Daily WebRTC não carregou.');
      return;
    }

    await leaveRoomInternal();
    stop2dEngine();
    dispose3dGlbEngine();
    setActiveLayer('tavus');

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
    if (anime2dEngine) {
      anime2dEngine.setState(currentState);
    }
    notifyBridge('onStateAcknowledged', currentState);
  }
};

try {
  if (window.AndroidBridge && typeof window.AndroidBridge.getInitialStateJson === 'function') {
    const init = JSON.parse(window.AndroidBridge.getInitialStateJson());
    if (init.state) currentState = init.state;
    if (init.avatarMode) currentAvatarMode = init.avatarMode;
    if (init.quality) currentQuality = init.quality;
    if (init.emotion) currentEmotion = init.emotion;
    if (typeof init.volume === 'number') currentVolume = init.volume;
    if (typeof init.micMuted === 'boolean') currentMicMuted = init.micMuted;
    if (init.videoFit) currentFitMode = init.videoFit;
  }
} catch (err) {
  console.warn('Initial state parse error:', err);
}

window.TavusStage.setAvatarMode(currentAvatarMode);
notifyBridge('onAvatarReady');
notifyBridge('onStateAcknowledged', currentState);
