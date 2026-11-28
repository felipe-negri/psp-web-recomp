// PSMF movies for scePsmfPlayer (browser build). A movie is an MPEG program
// stream with H.264 video (decoded here by WebCodecs) and ATRAC3+ audio (frames
// handed to the runtime, which decodes them with its own ATRAC3+ decoder).
// Everything is pulled: the guest asks for the frame due now and for the next
// audio frame, and the reader keeps a few of each ready ahead of time.
Module.psmf = (function () {
  const players = new Map();
  const kMaxFrames = 12, kMaxAudio = 48;

  function be32(b, i) { return ((b[i] << 24) | (b[i + 1] << 16) | (b[i + 2] << 8) | b[i + 3]) >>> 0; }
  function pts(b, i) { // 33-bit PTS in 5 bytes
    return ((b[i] >> 1) & 7) * 1073741824 + ((b[i + 1] << 7) | (b[i + 2] >> 1)) * 32768 + ((b[i + 3] << 7) | (b[i + 4] >> 1));
  }
  function hasIdr(au) {
    for (let i = 0; i + 4 < au.length; i++)
      if (au[i] === 0 && au[i + 1] === 0 && au[i + 2] === 1 && (au[i + 3] & 0x1f) === 5) return true;
    return false;
  }
  function profileOf(au) { // avc1.PPCCLL from the SPS
    for (let i = 0; i + 7 < au.length; i++)
      if (au[i] === 0 && au[i + 1] === 0 && au[i + 2] === 1 && (au[i + 3] & 0x1f) === 7) {
        const h = (x) => x.toString(16).padStart(2, '0');
        return 'avc1.' + h(au[i + 4]) + h(au[i + 5]) + h(au[i + 6]);
      }
    return 'avc1.4D401E';
  }

  function open(id, url) {
    close(id);
    const p = {
      frames: [], audio: [], eof: false, failed: false, closed: false, duration: 0,
      firstPts: -1, audioBytes: new Uint8Array(0), decoder: null, wake: null,
      canvas: null, ctx: null, pending: 0, decoded: 0, shown: 0,
    };
    players.set(id, p);
    run(p, url).catch((e) => { p.failed = true; p.eof = true; console.warn('[psmf] ' + url + ': ' + e); });
  }

  function waitRoom(p) {
    if (p.closed) return Promise.resolve();
    const busy = p.frames.length + p.pending >= kMaxFrames || p.audio.length >= kMaxAudio;
    return busy ? new Promise((r) => { p.wake = r; }) : Promise.resolve();
  }

  async function run(p, url) {
    const response = await fetch(url);
    if (!response.ok || !response.body) throw new Error('HTTP ' + response.status);
    const reader = response.body.getReader();
    let buf = new Uint8Array(0);
    let pos = -1, es = new Uint8Array(0);
    const append = (chunk) => {
      const keep = pos < 0 ? buf : buf.subarray(pos);
      const next = new Uint8Array(keep.length + chunk.length);
      next.set(keep); next.set(chunk, keep.length);
      if (pos >= 0) pos = 0;
      buf = next;
    };
    // Access units start with an access unit delimiter (NAL 9); one PES can
    // carry several of them.
    const takeAus = (final) => {
      let start = -1, i = 0;
      for (; i + 3 < es.length; i++) {
        if (es[i] === 0 && es[i + 1] === 0 && es[i + 2] === 1 && (es[i + 3] & 0x1f) === 9) {
          const at = i > 0 && es[i - 1] === 0 ? i - 1 : i;
          if (start >= 0 && at > start) decodeVideo(p, es.subarray(start, at));
          start = at;
          i += 3;
        }
      }
      if (start < 0) return;
      if (final) { decodeVideo(p, es.subarray(start)); es = new Uint8Array(0); }
      else es = es.slice(start);
    };
    for (;;) {
      if (p.closed) { reader.cancel(); return; }
      const { value, done } = await reader.read();
      if (value) append(value);
      if (pos < 0 && buf.length >= 0x800) {
        if (String.fromCharCode(buf[0], buf[1], buf[2], buf[3]) !== 'PSMF') throw new Error('not PSMF');
        // presentation start/end: 6-byte big-endian 90 kHz values
        const s = (buf[0x54] * 1099511627776) + be32(buf, 0x56) + (buf[0x55] * 4294967296);
        const e = (buf[0x5a] * 1099511627776) + be32(buf, 0x5c) + (buf[0x5b] * 4294967296);
        p.duration = Math.max(0, (e - s) / 90); // ms
        pos = be32(buf, 8);
      }
      // Program stream packets.
      while (pos >= 0 && pos + 6 <= buf.length) {
        if (buf[pos] !== 0 || buf[pos + 1] !== 0 || buf[pos + 2] !== 1) { pos++; continue; }
        const sid = buf[pos + 3];
        if (sid === 0xba) {
          if (pos + 14 > buf.length) break;
          pos += 14 + (buf[pos + 13] & 7);
          continue;
        }
        if (sid === 0xb9) { pos += 4; continue; }
        const len = (buf[pos + 4] << 8) | buf[pos + 5];
        if (pos + 6 + len > buf.length) break;
        if (sid === 0xe0 || sid === 0xbd) {
          const hl = buf[pos + 8];
          const hasPts = (buf[pos + 7] & 0x80) !== 0;
          const payload = buf.subarray(pos + 9 + hl, pos + 6 + len);
          if (sid === 0xe0) {
            if (hasPts && p.firstPts < 0) p.firstPts = pts(buf, pos + 9);
            const joined = new Uint8Array(es.length + payload.length);
            joined.set(es); joined.set(payload, es.length);
            es = joined;
            takeAus(false);
          } else if (payload.length > 4 && payload[0] < 0x10) {
            addAudio(p, payload.subarray(4));
          }
        }
        pos += 6 + len;
      }
      if (done) break;
      await waitRoom(p);
    }
    takeAus(true);
    if (p.decoder && p.decoder.state === 'configured') await p.decoder.flush().catch(() => {});
    p.eof = true;
  }

  function addAudio(p, data) {
    const joined = new Uint8Array(p.audioBytes.length + data.length);
    joined.set(p.audioBytes); joined.set(data, p.audioBytes.length);
    let i = 0;
    while (i + 8 <= joined.length) {
      if (joined[i] !== 0x0f || joined[i + 1] !== 0xd0) { i++; continue; }
      const size = (((joined[i + 2] & 3) << 8) | joined[i + 3]) * 8 + 8;
      if (i + 8 + size > joined.length) break;
      p.audio.push(joined.slice(i + 8, i + 8 + size));
      i += 8 + size;
    }
    p.audioBytes = joined.slice(i);
  }

  function decodeVideo(p, data) {
    const au = data.slice();
    if (!p.decoder) {
      if (typeof VideoDecoder === 'undefined') { p.failed = true; return; }
      p.decoder = new VideoDecoder({
        output: (frame) => {
          if (p.closed) { frame.close(); return; }
          const w = frame.displayWidth, h = frame.displayHeight;
          if (!p.canvas) { p.canvas = new OffscreenCanvas(w, h); p.ctx = p.canvas.getContext('2d', { willReadFrequently: true }); }
          p.ctx.drawImage(frame, 0, 0, w, h);
          // Frames come out in display order, one per frame period (29.97 Hz).
          const t = (p.shown++) * 1001 / 30;
          frame.close();
          p.pending = Math.max(0, p.pending - 1);
          p.frames.push({ t, w, h, rgba: p.ctx.getImageData(0, 0, w, h).data });
        },
        error: (e) => { p.failed = true; console.warn('[psmf] video: ' + e.message); },
      });
      p.decoder.configure({ codec: profileOf(au), optimizeForLatency: true });
      p.needKey = true;
    }
    if (p.decoder.state !== 'configured') return;
    const key = hasIdr(au);
    if (p.needKey && !key) return; // the decoder starts at a key frame
    p.needKey = false;
    p.pending++;
    p.decoder.decode(new EncodedVideoChunk({ type: key ? 'key' : 'delta', timestamp: (p.decoded++) * 33367, data: au }));
  }

  function room(p) { if (p.wake) { const w = p.wake; p.wake = null; w(); } }

  // The frame due at `ms` (time since Start) copied into the guest buffer at
  // `dst` (stride in pixels, PSP pixel format); returns its time, or -1.
  function video(id, ms, dst, stride, format) {
    const p = players.get(id);
    if (!p) return -1;
    let pick = -1;
    while (p.frames.length && p.frames[0].t <= ms) { pick = 0; if (p.frames.length > 1 && p.frames[1].t <= ms) p.frames.shift(); else break; }
    if (pick < 0) return -1;
    const f = p.frames.shift();
    room(p);
    const heap = HEAPU8, w = Math.min(f.w, stride), src = f.rgba;
    for (let y = 0; y < f.h; y++) {
      if (format === 3) {
        heap.set(src.subarray(y * f.w * 4, y * f.w * 4 + w * 4), dst + y * stride * 4);
      } else {
        let o = dst + y * stride * 2, s = y * f.w * 4;
        for (let x = 0; x < w; x++, s += 4, o += 2) {
          const r = src[s], g = src[s + 1], b = src[s + 2];
          const v = format === 0 ? (r >> 3) | ((g >> 2) << 5) | ((b >> 3) << 11)
            : format === 1 ? (r >> 3) | ((g >> 3) << 5) | ((b >> 3) << 10) | 0x8000
            : (r >> 4) | ((g >> 4) << 4) | ((b >> 4) << 8) | 0xf000;
          heap[o] = v & 0xff; heap[o + 1] = v >> 8;
        }
      }
    }
    return f.t;
  }

  // Next ATRAC3+ frame into `dst` (at most `max` bytes): its size, 0 when none
  // is ready yet, -1 at the end of the stream.
  function audio(id, dst, max) {
    const p = players.get(id);
    if (!p) return -1;
    if (!p.audio.length) return p.eof ? -1 : 0;
    const a = p.audio.shift();
    room(p);
    if (a.length > max) return 0;
    HEAPU8.set(a, dst);
    return a.length;
  }

  // 0 loading, 1 playing, 2 finished (or failed); duration in ms once known.
  function state(id) {
    const p = players.get(id);
    if (!p) return 2;
    if (p.failed && !p.frames.length) return 2;
    if (p.eof && !p.frames.length && !p.audio.length && !p.pending) return 2;
    return p.firstPts < 0 ? 0 : 1;
  }
  function duration(id) { const p = players.get(id); return p ? p.duration : 0; }

  function close(id) {
    const p = players.get(id);
    if (!p) return;
    p.closed = true;
    room(p);
    try { if (p.decoder && p.decoder.state !== 'closed') p.decoder.close(); } catch (e) { /* closed */ }
    players.delete(id);
  }

  return { open, video, audio, state, duration, close };
})();
