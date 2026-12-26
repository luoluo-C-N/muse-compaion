import * as PIXI from 'pixi.js';
import { Live2DModel } from 'pixi-live2d-display/cubism4';

/**
 * Live2D 播放驱动层（占位模型：仙狐 Senko）。
 *
 * 与 3D 那套保持同一套对外接口（setEmotion / say / setSpeaking / setVolume /
 * setPointer / setFraming），Android 侧不用关心底下是 VRM 还是 Live2D。
 *
 * 注意：这个模型是第三方粉丝制作、且来自公开资源集合，仅用于技术联调，
 * 不能作为最终形象，也不能随应用分发。
 */

window.PIXI = PIXI;
Live2DModel.registerTicker(PIXI.Ticker);

const MODEL_URL = () => window.MUSE_LIVE2D_URL || '../senko/senko.model3.json';

/** 情绪 → Cubism 参数。模型参数不全时会被跳过，不会报错。 */
const EMOTIONS = {
  calm:      { mouthForm: 0.10, browL: 0.00, browR: 0.00, angleZ: 0,  angleY: 0,   cheek: 0.1 },
  happy:     { mouthForm: 1.00, browL: 0.60, browR: 0.60, angleZ: 0,  angleY: -2,  cheek: 0.9 },
  shy:       { mouthForm: 0.40, browL: 0.20, browR: 0.20, angleZ: 6,  angleY: 2,   cheek: 1.0, eyeBallX: -0.6 },
  sad:       { mouthForm: -0.80, browL: -0.70, browR: -0.70, angleZ: 0, angleY: -10, cheek: 0 },
  angry:     { mouthForm: -0.60, browL: -1.00, browR: -1.00, angleZ: 0, angleY: 6,  cheek: 0.3 },
  surprised: { mouthForm: 0.60, browL: 1.00, browR: 1.00, angleZ: 0,  angleY: -12, cheek: 0, mouthOpen: 0.5 },
  confused:  { mouthForm: -0.20, browL: 0.30, browR: -0.50, angleZ: 10, angleY: 0, cheek: 0.2 },
  smug:      { mouthForm: 0.70, browL: 0.30, browR: 0.10, angleZ: -8, angleY: -3, cheek: 0.5, eyeOpen: 0.6 },
  sleepy:    { mouthForm: 0.10, browL: -0.10, browR: -0.10, angleZ: 4, angleY: 10, cheek: 0.2, eyeOpen: 0.35 },
  worried:   { mouthForm: -0.40, browL: -0.40, browR: -0.40, angleZ: -5, angleY: 4, cheek: 0.2 }
};

const state = {
  app: null,
  model: null,
  ready: false,
  emotion: null,
  emotionCfg: EMOTIONS.calm,
  pointer: { x: 0, y: 0 },
  pointerSmooth: { x: 0, y: 0 },
  speaking: false,
  speakUntil: 0,
  externalVolume: -1,
  mouth: 0,
  framing: 'bust',
  fitZoom: 1,
  blink: { value: 0, next: 2, phase: 'idle', t: 0 },
  t: 0
};

/**
 * 情绪 → 模型自带动作的匹配关键字。
 * 不同模型的动作命名五花八门（Fox Hime 用 face_daxiao / face_jusang 这种），
 * 这里只做「文件名里含某个关键字就播它」，找不到就只走参数表情，不会报错。
 */
const EMOTION_MOTION_KEY = {
  calm: ['face_nor', 'face_weixiao', 'idle'],
  happy: ['face_daxiao', 'face_xiao', 'daxiao', 'happy'],
  shy: ['face_chongbai', 'face_weixiao_lianhong', 'lianhong', 'shy'],
  sad: ['face_jusang', 'face_kuqi', 'jusang', 'sad'],
  angry: ['face_daqi', 'daqiu', 'daq i', 'angry'],
  surprised: ['face_xingfen', 'face_haoqi', 'xingfen', 'surprised'],
  confused: ['face_yiwen', 'yiwen', 'confused'],
  smug: ['face_deyi', 'deyi', 'smug'],
  sleepy: ['sleep', 'kunao', 'face_jusang_tanqi'],
  worried: ['face_danyou', 'danyou', 'worried']
};

function lerp(a, b, k) { return a + (b - a) * k; }

/** 在模型自带的动作表里按关键字找一条，找到就播 */
function playEmotionMotion(emotion) {
  const model = state.model;
  if (!model || !model.internalModel) return false;
  const keys = EMOTION_MOTION_KEY[emotion];
  if (!keys) return false;

  let motions;
  try {
    motions = model.internalModel.settings.motions || {};
  } catch (e) {
    return false;
  }

  for (const group in motions) {
    const list = motions[group] || [];
    for (let i = 0; i < list.length; i++) {
      const file = (list[i].File || list[i].Name || '').toLowerCase();
      if (!file) continue;
      if (keys.some((k) => file.indexOf(k.toLowerCase()) >= 0)) {
        try {
          model.motion(group, i);
          return true;
        } catch (e) {
          return false;
        }
      }
    }
  }
  return false;
}

/** 让模型在动作播完后回到待机 */
function setupIdleGroup() {
  const model = state.model;
  if (!model || !model.internalModel) return;
  let motions;
  try {
    motions = model.internalModel.settings.motions || {};
  } catch (e) {
    return;
  }
  const groups = Object.keys(motions);
  if (!groups.length) return;
  const idleGroup = groups.find((g) => g && g.toLowerCase().indexOf('idle') >= 0) || groups[0];
  try {
    model.internalModel.motionManager.groups.idle = idleGroup;
    if (groups.indexOf('Idle') >= 0) model.motion('Idle');
    else model.motion(idleGroup, 0);
  } catch (e) {
    // 没有动作的模型走到这里不影响
  }
}

async function init(canvas) {
  const app = new PIXI.Application({
    view: canvas,
    backgroundAlpha: 0,
    antialias: true,
    autoDensity: true,
    resolution: Math.min(window.devicePixelRatio || 1, 2),
    width: canvas.clientWidth || window.innerWidth,
    height: canvas.clientHeight || window.innerHeight
  });
  state.app = app;

  window.addEventListener('resize', () => {
    app.renderer.resize(canvas.clientWidth || window.innerWidth, canvas.clientHeight || window.innerHeight);
    fit();
  });

  const model = await Live2DModel.from(MODEL_URL(), { autoInteract: false, autoUpdate: true });
  state.model = model;
  app.stage.addChild(model);

  model.anchor.set(0.5, 0);
  setupIdleGroup();

  fit();
  state.ready = true;

  app.ticker.add(tick, null, PIXI.UPDATE_PRIORITY.LOW);
}

/**
 * 构图：不同模型的画布裁切差别很大（有的是全身，有的本来就只有半身），
 * 所以按「画布高宽比」自适应：
 *  - 高瘦画布（全身模型）→ 半身时放大 1.85 倍并顶部对齐，裁掉腿部
 *  - 矮胖画布（本来就是半身/胸像）→ 直接整张铺满，不再放大
 * 清单里可以用 zoom 字段单独覆盖。
 */
function fit() {
  const model = state.model;
  if (!model || !state.app) return;
  const W = state.app.renderer.screen.width;
  const H = state.app.renderer.screen.height;
  model.scale.set(1);
  model.position.set(0, 0);
  const w = model.width;
  const h = model.height;
  if (!w || !h) return;

  const zoom = state.fitZoom || 1;
  const tall = h / w > 1.2;
  const base = Math.min(W / w, H / h);

  if (state.framing === 'full') {
    const s = base * 0.96 * zoom;
    model.scale.set(s, s);
    model.x = W / 2;
    model.y = (H - h * s) / 2;
  } else if (tall) {
    const s = base * 1.85 * zoom;
    model.scale.set(s, s);
    model.x = W / 2;
    model.y = -h * s * 0.02;
  } else {
    const s = base * 0.98 * zoom;
    model.scale.set(s, s);
    model.x = W / 2;
    model.y = (H - h * s) / 2;
  }
}

function tick() {
  const model = state.model;
  if (!model || !model.internalModel) return;
  const core = model.internalModel.coreModel;
  const dt = state.app.ticker.deltaMS / 1000;
  state.t += dt;

  const k = 1 - Math.pow(0.002, dt);
  state.pointerSmooth.x = lerp(state.pointerSmooth.x, state.pointer.x, k);
  state.pointerSmooth.y = lerp(state.pointerSmooth.y, state.pointer.y, k);

  const cfg = state.emotionCfg;
  const px = state.pointerSmooth.x;
  const py = state.pointerSmooth.y;

  // 头部与身体角度：情绪基准 + 指针跟随 + 呼吸摆动
  const sway = Math.sin(state.t * 0.9) * 1.2;
  setParam(core, 'ParamAngleX', (cfg.angleX || 0) + px * 22 + sway * 0.5);
  setParam(core, 'ParamAngleY', (cfg.angleY || 0) + py * 16 + Math.sin(state.t * 1.4) * 1.5);
  setParam(core, 'ParamAngleZ', (cfg.angleZ || 0) + Math.sin(state.t * 0.7) * 1.5);
  setParam(core, 'ParamBodyAngleX', px * 8 + sway * 0.4);
  setParam(core, 'ParamBodyAngleZ', Math.sin(state.t * 0.6) * 1.5);
  setParam(core, 'ParamBreath', (Math.sin(state.t * 1.6) + 1) * 0.5);

  // 眼珠
  setParam(core, 'ParamEyeBallX', (cfg.eyeBallX || 0) + px * 0.8);
  setParam(core, 'ParamEyeBallY', (cfg.eyeBallY || 0) + py * 0.8);

  // 表情
  setParam(core, 'ParamMouthForm', cfg.mouthForm || 0);
  setParam(core, 'ParamBrowLY', cfg.browL || 0);
  setParam(core, 'ParamBrowRY', cfg.browR || 0);
  setParam(core, 'ParamCheek', cfg.cheek || 0);

  // 眨眼：情绪指定了半睁就固定，否则交给框架自带的自动眨眼
  if (typeof cfg.eyeOpen === 'number') {
    setParam(core, 'ParamEyeLOpen', cfg.eyeOpen);
    setParam(core, 'ParamEyeROpen', cfg.eyeOpen);
  }

  // 口型
  const now = performance.now();
  const talking = state.speaking && now < state.speakUntil;
  let goal = 0;
  if (talking) {
    if (state.externalVolume >= 0) {
      goal = Math.min(Math.max(state.externalVolume, 0), 1);
    } else {
      const a = Math.sin(state.t * 17) * 0.5 + Math.sin(state.t * 31.7 + 1.3) * 0.3 + Math.sin(state.t * 7.3) * 0.2;
      goal = 0.15 + Math.abs(a) * 0.55;
    }
  } else if (typeof cfg.mouthOpen === 'number') {
    goal = cfg.mouthOpen;
  }
  state.mouth = lerp(state.mouth, goal, k);
  setParam(core, 'ParamMouthOpenY', state.mouth);
}

function setParam(core, id, value) {
  try {
    core.setParameterValueById(id, value, 1);
  } catch (e) {
    // 模型没有这个参数就跳过
  }
}

// ---------------------------------------------------------------- 对外接口

const api = {
  get ready() { return state.ready; },

  setEmotion(name, intensity = 1) {
    const key = EMOTIONS[name] ? name : 'calm';
    const src = EMOTIONS[key];
    const cfg = {};
    for (const k in src) {
      const v = src[k];
      cfg[k] = (k === 'mouthForm' || k === 'angleX' || k === 'angleY' || k === 'angleZ')
        ? v * intensity
        : v;
    }
    state.emotion = key;
    state.emotionCfg = cfg;
    playEmotionMotion(key);
    return key;
  },

  getEmotion() { return state.emotion; },

  say(text, options = {}) {
    const chars = (text || '').length || 4;
    const seconds = options.duration || Math.min(Math.max(chars * 0.16, 1.2), 20);
    state.speaking = true;
    state.speakUntil = performance.now() + seconds * 1000;
    state.externalVolume = -1;
    return seconds;
  },

  setSpeaking(on) {
    state.speaking = !!on;
    state.speakUntil = on ? performance.now() + 60000 : 0;
    if (!on) state.externalVolume = -1;
  },

  setVolume(v) {
    state.externalVolume = v < 0 ? -1 : Math.min(Math.max(v, 0), 1);
  },

  setPointer(x, y) {
    state.pointer.x = Math.min(Math.max(x, -1), 1);
    state.pointer.y = Math.min(Math.max(y, -1), 1);
  },

  setFraming(mode) {
    state.framing = mode === 'full' ? 'full' : 'bust';
    fit();
  },

  /** 播放指定动作组（这个模型有 Idle / Tap / Taphead） */
  motion(group) {
    try { state.model.motion(group); } catch (e) {}
  },

  showUI(on) {
    const el = document.getElementById('ui');
    if (el) el.style.display = on ? 'flex' : 'none';
  },

  stats() {
    return {
      emotion: state.emotion,
      mouth: Number(state.mouth.toFixed(3)),
      ready: state.ready
    };
  }
};

function mountUI() {
  const ui = document.getElementById('ui');
  if (!ui) return;
  const list = ['calm', 'happy', 'shy', 'sad', 'angry', 'surprised', 'confused', 'smug', 'sleepy', 'worried'];
  for (const name of list) {
    const b = document.createElement('button');
    b.textContent = name;
    b.onclick = () => api.setEmotion(name);
    ui.appendChild(b);
  }
  const say = document.createElement('button');
  say.textContent = '说话';
  say.onclick = () => api.say('今天也在陪你一起看屏幕哦');
  ui.appendChild(say);

  const f = document.createElement('button');
  f.textContent = '全身/半身';
  f.onclick = () => api.setFraming(state.framing === 'bust' ? 'full' : 'bust');
  ui.appendChild(f);
}

/**
 * 模型切换器：读 packs.json 清单，选中后带 ?model= 重新进入页面。
 * 清单不存在时自动隐藏，不影响单模型页面。
 */
async function initSwitcher() {
  const sel = document.getElementById('packSel');
  if (!sel) return;
  const q = new URLSearchParams(location.search);
  const manifestUrl = q.get('manifest') || '../packs.json';
  // 独立包（ui=0）没有清单，直接不启用切换器，避免多余请求
  if (q.get('ui') === '0' && !q.get('manifest')) {
    const box = document.getElementById('switcher');
    if (box) box.style.display = 'none';
    return;
  }
  try {
    const res = await fetch(manifestUrl, { cache: 'no-store' });
    if (!res.ok) throw new Error(res.status);
    const list = await res.json();
    if (!Array.isArray(list) || !list.length) throw new Error('empty');
    const cur = q.get('model') || window.MUSE_LIVE2D_URL || '';
    for (const p of list) {
      const o = document.createElement('option');
      o.value = p.model;
      o.textContent = p.name || p.id;
      const hit = cur && (cur === p.model || cur.endsWith(p.model.replace(/^\//, '')));
      if (hit) {
        o.selected = true;
        if (p.zoom) state.fitZoom = Number(p.zoom) || 1;
      }
      sel.appendChild(o);
    }
    sel.onchange = () => {
      const u = new URL(location.href);
      u.searchParams.set('model', sel.value);
      location.href = u.toString();
    };
  } catch (e) {
    const box = document.getElementById('switcher');
    if (box) box.style.display = 'none';
  }
}

async function boot() {
  const canvas = document.getElementById('stage');
  window.MuseLive2D = api;
  window.musePet = api;
  mountUI();
  await initSwitcher();
  if (new URLSearchParams(location.search).get('ui') === '0') api.showUI(false);

  canvas.addEventListener('pointermove', (e) => {
    const r = canvas.getBoundingClientRect();
    api.setPointer(((e.clientX - r.left) / r.width) * 2 - 1, -(((e.clientY - r.top) / r.height) * 2 - 1));
  });
  canvas.addEventListener('pointerleave', () => api.setPointer(0, 0));

  try {
    await init(canvas);
    api.setEmotion('calm');
    document.getElementById('loading')?.remove();
  } catch (err) {
    console.error(err);
    const el = document.getElementById('progress');
    if (el) el.textContent = '模型加载失败：' + (err?.message || err);
  }
}

boot();
