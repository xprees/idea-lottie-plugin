// Renders frames of one animation to PNG for the MCP tool lottie_render_frame. Driven like the preview page: the IDE injects
// window.__lottieBridge and calls window.lottiePreview.init(config); the frames come back as one message of PNG data URLs.
import { DotLottie } from './player/dotlottie-web.js';

function send(msg) {
  try {
    if (window.__lottieBridge) window.__lottieBridge(JSON.stringify(msg));
  } catch (e) {
    console.error(e);
  }
}

async function run(config) {
  const response = await fetch('../data/animation');
  const data = config.kind === 'json' ? await response.text() : await response.arrayBuffer();
  const canvas = document.createElement('canvas');
  canvas.width = config.width;
  canvas.height = config.height;
  let player;
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('Timed out loading the animation')), 20000);
    player = new DotLottie({
      data,
      canvas,
      autoplay: false,
      loop: false,
      ...(config.animationId ? { animationId: config.animationId } : {}),
      ...(config.themeId ? { themeId: config.themeId } : {}),
      ...(config.background ? { backgroundColor: config.background } : {}),
      layout: { fit: 'contain', align: [0.5, 0.5] },
      renderConfig: { autoResize: false, devicePixelRatio: 1, freezeOnOffscreen: false },
    });
    player.addEventListener('load', () => { clearTimeout(timer); resolve(); });
    player.addEventListener('loadError', (e) => { clearTimeout(timer); reject(e.error || new Error('The animation could not be loaded')); });
  });
  try {
    const last = Math.max(0, player.totalFrames - 1);
    if (config.video) {
      send({ type: 'video', data: await record(player, canvas, config, last) });
      return;
    }
    const images = [];
    for (const frame of config.frames) {
      const rendered = new Promise((resolve) => {
        const timer = setTimeout(resolve, 1500);
        const handler = () => { clearTimeout(timer); player.removeEventListener('render', handler); resolve(); };
        player.addEventListener('render', handler);
      });
      player.setFrame(Math.min(Math.max(0, frame), last));
      await rendered;
      images.push(canvas.toDataURL('image/png'));
    }
    send({ type: 'rendered', images });
  } finally {
    player.destroy();
  }
}

/** Waits for the player to draw frame [frame]. */
async function show(player, frame) {
  const rendered = new Promise((resolve) => {
    const timer = setTimeout(resolve, 1500);
    const handler = () => { clearTimeout(timer); player.removeEventListener('render', handler); resolve(); };
    player.addEventListener('render', handler);
  });
  player.setFrame(frame);
  await rendered;
}

/**
 * Encodes the frames into a WebM video with WebCodecs: every frame gets its own timestamp, so none is dropped however long it takes
 * to draw (MediaRecorder runs in real time and drops frames). Falls back to MediaRecorder where WebCodecs is missing.
 */
async function record(player, canvas, config, last) {
  const fps = config.video.fps;
  if (typeof VideoEncoder === 'undefined') return recordRealtime(player, canvas, config, last);
  const base = { width: canvas.width, height: canvas.height, bitrate: config.video.bitrate || 4000000, framerate: fps };
  let codec = null;
  for (const [webcodec, matroska] of [['vp09.00.10.08', 'V_VP9'], ['vp8', 'V_VP8']]) {
    const support = await VideoEncoder.isConfigSupported({ ...base, codec: webcodec }).catch(() => null);
    if (support && support.supported) { codec = { webcodec, matroska }; break; }
  }
  if (!codec) return recordRealtime(player, canvas, config, last);
  const chunks = [];
  let failure = null;
  const encoder = new VideoEncoder({
    output: (chunk) => {
      const data = new Uint8Array(chunk.byteLength);
      chunk.copyTo(data);
      chunks.push({ key: chunk.type === 'key', ms: Math.round(chunk.timestamp / 1000), data });
    },
    error: (e) => { failure = e; },
  });
  encoder.configure({ ...base, codec: codec.webcodec });
  const keyEvery = Math.max(1, Math.round(fps * 2));
  for (let i = 0; i < config.frames.length; i++) {
    if (failure) throw failure;
    await show(player, Math.min(Math.max(0, config.frames[i]), last));
    const frame = new VideoFrame(canvas, { timestamp: Math.round((i * 1e6) / fps), duration: Math.round(1e6 / fps) });
    encoder.encode(frame, { keyFrame: i % keyEvery === 0 });
    frame.close();
    while (encoder.encodeQueueSize > 4) await new Promise((r) => setTimeout(r, 1));
  }
  await encoder.flush();
  encoder.close();
  if (failure) throw failure;
  const bytes = webm(chunks, codec.matroska, canvas.width, canvas.height, (config.frames.length * 1000) / fps);
  return 'data:video/webm;base64,' + base64(bytes);
}

function base64(bytes) {
  let binary = '';
  for (let i = 0; i < bytes.length; i += 0x8000) binary += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(binary);
}

/** A minimal WebM (Matroska) file: one video track, a cluster per key frame, SimpleBlocks in millisecond timecodes. */
function webm(chunks, codecId, width, height, durationMs) {
  const id = (...b) => b;
  const size = (n) => { const out = [0x01]; for (let i = 6; i >= 0; i--) out.push(Math.floor(n / 2 ** (8 * i)) & 0xff); return out; };
  const uint = (n) => { const out = []; do { out.unshift(n & 0xff); n = Math.floor(n / 256); } while (n > 0); return out; };
  const concat = (parts) => {
    let length = 0;
    for (const p of parts) length += p.length;
    const out = new Uint8Array(length);
    let at = 0;
    for (const p of parts) { out.set(p, at); at += p.length; }
    return out;
  };
  const el = (idBytes, payload) => {
    const body = payload instanceof Uint8Array ? payload : Array.isArray(payload) && payload.every((p) => p instanceof Uint8Array) ? concat(payload) : new Uint8Array(payload);
    return concat([new Uint8Array(idBytes), new Uint8Array(size(body.length)), body]);
  };
  const str = (s) => new TextEncoder().encode(s);
  const float = (f) => { const b = new Uint8Array(8); new DataView(b.buffer).setFloat64(0, f); return b; };
  const header = el(id(0x1a, 0x45, 0xdf, 0xa3), [
    el(id(0x42, 0x86), uint(1)), el(id(0x42, 0xf7), uint(1)), el(id(0x42, 0xf2), uint(4)), el(id(0x42, 0xf3), uint(8)),
    el(id(0x42, 0x82), str('webm')), el(id(0x42, 0x87), uint(4)), el(id(0x42, 0x85), uint(2)),
  ]);
  const info = el(id(0x15, 0x49, 0xa9, 0x66), [
    el(id(0x2a, 0xd7, 0xb1), uint(1000000)), el(id(0x44, 0x89), float(durationMs)),
    el(id(0x4d, 0x80), str('Lottie for JetBrains IDEs')), el(id(0x57, 0x41), str('Lottie for JetBrains IDEs')),
  ]);
  const tracks = el(id(0x16, 0x54, 0xae, 0x6b), [el(id(0xae), [
    el(id(0xd7), uint(1)), el(id(0x73, 0xc5), uint(1)), el(id(0x83), uint(1)), el(id(0x86), str(codecId)),
    el(id(0x9c), uint(0)),
    el(id(0xe0), [el(id(0xb0), uint(width)), el(id(0xba), uint(height))]),
  ])]);
  const clusters = [];
  let current = null;
  for (const c of chunks) {
    if (!current || c.key || c.ms - current.start > 30000) {
      current = { start: c.ms, blocks: [] };
      clusters.push(current);
    }
    const rel = c.ms - current.start;
    current.blocks.push(el(id(0xa3), concat([new Uint8Array([0x81, (rel >> 8) & 0xff, rel & 0xff, c.key ? 0x80 : 0x00]), c.data])));
  }
  const body = [info, tracks, ...clusters.map((c) => el(id(0x1f, 0x43, 0xb6, 0x75), [el(id(0xe7), uint(c.start)), ...c.blocks]))];
  return concat([header, el(id(0x18, 0x53, 0x80, 0x67), body)]);
}

/** Renders the frames one by one into a WebM video with MediaRecorder, paced at the frame rate (may drop frames). */
async function recordRealtime(player, canvas, config, last) {
  const fps = config.video.fps;
  const stream = canvas.captureStream(0);
  const track = stream.getVideoTracks()[0];
  const type = ['video/webm;codecs=vp9', 'video/webm;codecs=vp8', 'video/webm'].find((t) => MediaRecorder.isTypeSupported(t));
  if (!type) throw new Error('This IDE runtime cannot encode WebM video');
  const recorder = new MediaRecorder(stream, { mimeType: type, videoBitsPerSecond: config.video.bitrate || 8000000 });
  const chunks = [];
  recorder.ondataavailable = (e) => { if (e.data && e.data.size) chunks.push(e.data); };
  const stopped = new Promise((resolve) => { recorder.onstop = resolve; });
  recorder.start();
  const started = performance.now();
  for (let i = 0; i < config.frames.length; i++) {
    await show(player, Math.min(Math.max(0, config.frames[i]), last));
    // keep real time: frame i is shown at i / fps
    const wait = started + (i * 1000) / fps - performance.now();
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    track.requestFrame();
  }
  await new Promise((r) => setTimeout(r, 1000 / fps));
  recorder.stop();
  await stopped;
  const blob = new Blob(chunks, { type: 'video/webm' });
  return 'data:video/webm;base64,' + base64(new Uint8Array(await blob.arrayBuffer()));
}

window.lottiePreview = {
  init(config) {
    DotLottie.setWasmUrl(config.wasmUrl);
    run(config).catch((e) => send({ type: 'renderError', message: String((e && e.message) || e) }));
  },
};
