// The Lottie diff viewer: both versions of an animation (data/a and data/b), rendered with the preview's player and kept on the
// same moment of the animation. "side" shows them next to each other, "difference" marks the pixels that differ, "overlay" draws
// the new version half transparent over the old one. Driven like the preview page: the IDE injects window.__lottieBridge and calls
// window.lottiePreview.init(config), then play/pause/seek/setMode/setAnimation/setLoop.
//
// The timeline is in frames of the reference side (the new version when there is one) and covers the longer of the two; the
// other side is shown at the same time in seconds, holding its last frame when it is shorter.
import { DotLottie } from './player/dotlottie-web.js';

/** A pixel counts as different when a channel differs by more than this (out of 255), like the optimizer's check. */
const PIXEL_THRESHOLD = 24;
/** Largest canvas (in pixels) the difference is computed on while playing. */
const MAX_PIXELS = 1200 * 1200;
/** Frames compared for the timeline's changes lane, and the size they are rendered at. */
const MAX_SAMPLES = 150;
const SAMPLE_SIZE = 160;
const HIGHLIGHT = [229, 38, 110];

const stage = document.getElementById('stage');
const panes = [0, 1].map((i) => {
  const root = document.getElementById(`pane-${i}`);
  return { root, title: root.querySelector('.title'), box: root.querySelector('.box'), canvas: root.querySelector('canvas'), note: root.querySelector('.note') };
});
const mix = (() => {
  const root = document.getElementById('pane-mix');
  return { root, title: root.querySelector('.title'), box: root.querySelector('.box'), canvas: root.querySelector('canvas') };
})();

let config = null;
let data = [null, null];
let sides = [null, null]; // { player, frames, fps, width, height } once loaded
let mode = 'side';
let loop = true;
let playing = false;
let frame = 0; // in reference frames
let lastFrame = 0;
let fps = 30;
let generation = 0; // bumped on every (re)load, stops work for an older one
let lastReport = 0;
let lastClock = 0;

function send(msg) {
  try {
    if (window.__lottieBridge) window.__lottieBridge(JSON.stringify(msg));
  } catch (e) {
    console.error(e);
  }
}

// The canvas has the keyboard focus after a click: hand the playback keys to the plugin (PlaybackKeys.kt), like the preview.
const PLAYBACK_KEYS = new Set([' ', 'ArrowLeft', 'ArrowRight', 'Home', 'End', 'l', 'L']);
document.addEventListener('keydown', (e) => {
  if (!PLAYBACK_KEYS.has(e.key) || e.isComposing) return;
  e.preventDefault();
  send({ type: 'key', key: e.key, shift: e.shiftKey, ctrl: e.ctrlKey, meta: e.metaKey, alt: e.altKey });
});

async function fetchSide(i) {
  const side = config.sides[i];
  if (!side.present) return null;
  const response = await fetch(`../data/${i === 0 ? 'a' : 'b'}`);
  return side.kind === 'json' ? response.text() : response.arrayBuffer();
}

function createPlayer(source, kind, canvas, animationId) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('Timed out loading the animation')), 20000);
    const player = new DotLottie({
      data: source,
      canvas,
      autoplay: false,
      loop: false,
      ...(kind === 'lottie' && animationId ? { animationId } : {}),
      layout: { fit: 'contain', align: [0.5, 0.5] },
      renderConfig: { autoResize: false, devicePixelRatio: window.devicePixelRatio || 1, freezeOnOffscreen: false },
    });
    player.addEventListener('load', () => { clearTimeout(timer); resolve(player); });
    player.addEventListener('loadError', (e) => {
      clearTimeout(timer);
      player.destroy();
      reject(e.error || new Error('The animation could not be loaded'));
    });
  });
}

function describe(player) {
  const size = typeof player.animationSize === 'function' ? player.animationSize() : null;
  const frames = Math.max(1, Math.floor(player.totalFrames || 1));
  const duration = player.duration || 0;
  return { player, frames, fps: duration > 0 ? frames / duration : 30, width: size?.width || 0, height: size?.height || 0 };
}

function showNote(i, text) {
  panes[i].note.textContent = text || '';
  panes[i].note.hidden = !text;
  panes[i].canvas.style.visibility = text ? 'hidden' : '';
}

/** The side whose frames the timeline counts: the new version when it loaded, else the old one. */
function reference() {
  return sides[1] || sides[0];
}

/** (Re)loads both players for [animationIds] (one per side: null for JSON, the id for a .lottie, false when it has no such id). */
async function load(animationIds) {
  const current = ++generation;
  pause();
  sides.forEach((s) => s?.player.destroy());
  sides = [null, null];
  const errors = [null, null];
  await Promise.all([0, 1].map(async (i) => {
    const side = config.sides[i];
    if (!side.present) {
      showNote(i, config.text.missing);
      return;
    }
    if (animationIds[i] === false) {
      errors[i] = config.text.missingAnimation;
      showNote(i, errors[i]);
      return;
    }
    try {
      const player = await createPlayer(data[i], side.kind, panes[i].canvas, animationIds[i]);
      if (current !== generation) { player.destroy(); return; }
      sides[i] = describe(player);
      showNote(i, null);
    } catch (e) {
      errors[i] = String((e && e.message) || e);
      showNote(i, errors[i]);
    }
  }));
  if (current !== generation) return;
  const ref = reference();
  fps = ref ? ref.fps : 30;
  const seconds = Math.max(...sides.map((s) => (s ? s.frames / s.fps : 0)));
  lastFrame = ref ? Math.max(0, Math.ceil(seconds * fps) - 1) : 0;
  frame = Math.min(frame, lastFrame);
  layout();
  send({ type: 'loaded', lastFrame, fps, errors, comparable: !!(sides[0] && sides[1]) });
  if (config.autoplay !== false) play();
  computeChanges(current);
}

/** The frame of side [s] at reference frame [f]. */
function sideFrame(s, f) {
  return Math.min(s.frames - 1, Math.max(0, (f / fps) * s.fps));
}

/** Sizes every canvas to fit the visible box with the reference animation's aspect, then redraws. */
function layout() {
  const box = (mode === 'side' ? panes[1].box : mix.box).getBoundingClientRect();
  const ref = reference();
  const aspect = ref && ref.width > 0 && ref.height > 0 ? ref.width / ref.height : 1;
  const availW = Math.max(1, box.width - 24);
  const availH = Math.max(1, box.height - 24);
  let w = availW;
  let h = w / aspect;
  if (h > availH) { h = availH; w = h * aspect; }
  const dpr = window.devicePixelRatio || 1;
  let pw = Math.max(1, Math.round(w * dpr));
  let ph = Math.max(1, Math.round(h * dpr));
  const shrink = Math.sqrt(Math.min(1, MAX_PIXELS / (pw * ph)));
  pw = Math.max(1, Math.round(pw * shrink));
  ph = Math.max(1, Math.round(ph * shrink));
  for (const canvas of [panes[0].canvas, panes[1].canvas, mix.canvas]) {
    canvas.width = pw;
    canvas.height = ph;
    canvas.style.width = `${pw / dpr}px`;
    canvas.style.height = `${ph / dpr}px`;
  }
  sides.forEach((s) => s?.player.resize());
  draw(true);
}

/** Shows reference frame [frame] on both sides (setFrame draws synchronously) and the comparison when one is shown. */
function draw(force) {
  sides.forEach((s) => {
    if (!s) return;
    const target = sideFrame(s, frame);
    if (force || Math.abs((s.player.currentFrame ?? -1) - target) > 1e-3) s.player.setFrame(target);
  });
  let share = null;
  if (mode === 'difference') share = drawDifference();
  else if (mode === 'overlay') drawOverlay();
  // side by side: counted only when paused, reading both canvases back every frame would slow playback down
  else if (!playing && sides[0] && sides[1]) share = mismatch(pixels(panes[0].canvas), pixels(panes[1].canvas));
  return share;
}

function pixels(canvas) {
  return canvas.getContext('2d', { willReadFrequently: true }).getImageData(0, 0, canvas.width, canvas.height).data;
}

function differs(a, b, i) {
  return Math.abs(a[i] - b[i]) > PIXEL_THRESHOLD || Math.abs(a[i + 1] - b[i + 1]) > PIXEL_THRESHOLD ||
    Math.abs(a[i + 2] - b[i + 2]) > PIXEL_THRESHOLD || Math.abs(a[i + 3] - b[i + 3]) > PIXEL_THRESHOLD;
}

/** The share (0..1) of pixels that differ. */
function mismatch(a, b) {
  let count = 0;
  for (let i = 0; i < a.length; i += 4) if (differs(a, b, i)) count++;
  return count / (a.length / 4);
}

function empty(canvas) {
  return new Uint8ClampedArray(canvas.width * canvas.height * 4);
}

/** Differing pixels in the highlight color over a faint grey copy of the new version. */
function drawDifference() {
  const w = mix.canvas.width, h = mix.canvas.height;
  const a = sides[0] ? pixels(panes[0].canvas) : empty(mix.canvas);
  const b = sides[1] ? pixels(panes[1].canvas) : empty(mix.canvas);
  const ctx = mix.canvas.getContext('2d');
  const out = ctx.createImageData(w, h);
  const o = out.data;
  let count = 0;
  for (let i = 0; i < o.length; i += 4) {
    if (differs(a, b, i)) {
      o[i] = HIGHLIGHT[0]; o[i + 1] = HIGHLIGHT[1]; o[i + 2] = HIGHLIGHT[2]; o[i + 3] = 255;
      count++;
    } else {
      const grey = (b[i] * 0.3 + b[i + 1] * 0.59 + b[i + 2] * 0.11) | 0;
      o[i] = grey; o[i + 1] = grey; o[i + 2] = grey; o[i + 3] = b[i + 3] * 0.3;
    }
  }
  ctx.putImageData(out, 0, 0);
  return count / (o.length / 4);
}

/** The old version, with the new one half transparent on top. */
function drawOverlay() {
  const ctx = mix.canvas.getContext('2d');
  ctx.clearRect(0, 0, mix.canvas.width, mix.canvas.height);
  ctx.globalAlpha = 1;
  if (sides[0]) ctx.drawImage(panes[0].canvas, 0, 0);
  ctx.globalAlpha = 0.5;
  if (sides[1]) ctx.drawImage(panes[1].canvas, 0, 0);
  ctx.globalAlpha = 1;
}

function report(share, force) {
  const now = performance.now();
  if (!force && now - lastReport < 50) return;
  lastReport = now;
  send({ type: 'frame', frame, share });
}

function tick(now) {
  if (!playing) return;
  const elapsed = Math.min(0.25, (now - lastClock) / 1000);
  lastClock = now;
  let next = frame + elapsed * fps;
  if (next > lastFrame) {
    if (loop && lastFrame > 0) next = next % (lastFrame + 1);
    else {
      next = lastFrame;
      frame = next;
      report(draw(false), true);
      pause();
      return;
    }
  }
  frame = next;
  report(draw(false), false);
  requestAnimationFrame(tick);
}

function play() {
  if (playing || !reference() || lastFrame <= 0) return;
  if (frame >= lastFrame && !loop) frame = 0;
  playing = true;
  lastClock = performance.now();
  send({ type: 'playing', playing: true });
  requestAnimationFrame(tick);
}

function pause() {
  if (!playing) return;
  playing = false;
  frame = Math.round(frame);
  report(draw(false), true);
  send({ type: 'playing', playing: false });
}

/**
 * Compares up to MAX_SAMPLES frames spread over the timeline on small offscreen copies of both players, for the timeline's
 * changes lane. Results are sent in batches while the work goes on; a newer load stops it.
 */
async function computeChanges(current) {
  if (!sides[0] || !sides[1]) return;
  const samples = Math.max(1, Math.min(MAX_SAMPLES, Math.floor(lastFrame) + 1));
  const ref = reference();
  const aspect = ref.width > 0 && ref.height > 0 ? ref.width / ref.height : 1;
  const w = aspect >= 1 ? SAMPLE_SIZE : Math.max(1, Math.round(SAMPLE_SIZE * aspect));
  const h = aspect >= 1 ? Math.max(1, Math.round(SAMPLE_SIZE / aspect)) : SAMPLE_SIZE;
  const copies = [];
  try {
    for (let i = 0; i < 2; i++) {
      const canvas = document.createElement('canvas');
      canvas.width = w;
      canvas.height = h;
      const player = await createPlayer(data[i], config.sides[i].kind, canvas, config.animationIds[i]);
      copies.push({ player, canvas, side: sides[i] });
      if (current !== generation) return;
    }
    const shares = [];
    send({ type: 'changes', samples, shares });
    for (let n = 0; n < samples; n++) {
      if (current !== generation) return;
      const f = samples === 1 ? 0 : (n * lastFrame) / (samples - 1);
      copies.forEach((c) => c.player.setFrame(sideFrame(c.side, f)));
      shares.push(mismatch(pixels(copies[0].canvas), pixels(copies[1].canvas)));
      if (shares.length % 10 === 0 || n === samples - 1) {
        send({ type: 'changes', samples, shares });
        await new Promise((r) => setTimeout(r, 0)); // let playback and input run
      }
    }
  } catch (e) {
    console.error(e);
  } finally {
    copies.forEach((c) => c.player.destroy());
  }
}

let resizeTimer = 0;
new ResizeObserver(() => {
  clearTimeout(resizeTimer);
  resizeTimer = setTimeout(() => { if (config) layout(); }, 30);
}).observe(stage);

window.lottiePreview = {
  async init(cfg) {
    config = cfg;
    mode = cfg.mode || 'side';
    loop = cfg.loop !== false;
    for (const [name, value] of Object.entries(cfg.colors || {})) document.documentElement.style.setProperty(`--${name}`, value);
    panes[0].title.textContent = cfg.sides[0].title || '';
    panes[1].title.textContent = cfg.sides[1].title || '';
    stage.className = `mode-${mode}`;
    updateMixTitle();
    DotLottie.setWasmUrl(cfg.wasmUrl);
    send({ type: 'ready' });
    try {
      data = await Promise.all([fetchSide(0), fetchSide(1)]);
      await load(cfg.animationIds);
    } catch (e) {
      send({ type: 'error', message: String((e && e.message) || e) });
    }
  },
  play,
  pause,
  toggle() { if (playing) pause(); else play(); },
  seek(f) {
    pause();
    frame = Math.min(Math.max(0, f), lastFrame);
    report(draw(false), true);
  },
  setLoop(value) { loop = value; },
  setMode(value) {
    mode = value;
    stage.className = `mode-${mode}`;
    updateMixTitle();
    layout();
    report(draw(true), true);
  },
  setAnimation(ids, missingAnimation) {
    config.animationIds = ids;
    if (missingAnimation) config.text.missingAnimation = missingAnimation;
    load(ids);
  },
};

function updateMixTitle() {
  if (!config) return;
  mix.title.textContent = mode === 'difference' ? config.text.difference : config.text.overlay;
}
