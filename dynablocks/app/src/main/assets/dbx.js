// injected at document start (before any page script) into dynablocks.org frames.
// - owns requestAnimationFrame: page callbacks run from our vsync pump, which
//   can lock the page to 30 fps and measures real game fps + game speed
// - caps devicePixelRatio and can force webgl antialiasing off
// - renders webgl canvases at a fraction of the size the page asks for, while
//   keeping css size (on-screen size) and every size the page can read unchanged,
//   so touch/pointer math in the page stays correct
// - scales gl.viewport/gl.scissor only while the default framebuffer is bound,
//   so render targets the page creates are untouched
(function () {
  'use strict';
  if (window.__dbx) return;

  var CFG = /*DBX_CFG*/{ dynamic: true, manual: 1, start: 0, thermalCap: 1, report: true, fpsLock: 30, dprCap: 1, msaa: false, upscale: true, sharp: 0.8 }/*END*/;

  // debug log: lines go to the app (settings -> show log), last 200 kept here too
  var logLines = [];
  function log(msg) {
    var line = (performance.now() / 1000).toFixed(2) + 's ' + msg;
    logLines.push(line);
    if (logLines.length > 200) logLines.shift();
    try { var n = window.dbxNative; if (n && n.postMessage) n.postMessage(JSON.stringify({ log: line })); } catch (e) {}
  }
  var errCount = 0;
  window.addEventListener('error', function (e) {
    if (errCount++ < 30) log('page error: ' + e.message + ' @' + String(e.filename || '').split('/').pop() + ':' + e.lineno);
  });
  log('script start ' + location.href + ' ua ' + navigator.userAgent.replace(/.*(Chrome\/[\d.]+).*/, '$1'));
  var MIN = 0.35;         // hard floor: never below 35%
  // fps we want at minimum = the lock, or 60 unlocked. a 1s window below LOW
  // counts as "missing it", at/above HIGH as "comfortably hitting it"
  function target() { return CFG.fpsLock > 0 ? CFG.fpsLock : 60; }
  function lowMark() { return target() * 0.94; }
  function highMark() { return target() * 0.985; }

  // dynablocks clamps its frame delta to 50 ms, so below 20 fps the game itself
  // runs in slow motion. game speed = clamped time / real time
  var MAX_STEP = 50;

  // ------------------------------------------------------- devicePixelRatio cap
  // the game renders at min(devicePixelRatio, 2). on a 2.75x phone that's 2x
  // css pixels, i.e. 4x the pixels of 1x. read once per page load (renderers
  // are created with it), so changing it needs a reload
  var realDpr = window.devicePixelRatio || 1;
  try {
    Object.defineProperty(window, 'devicePixelRatio', {
      configurable: true, enumerable: true,
      get: function () { return CFG.dprCap > 0 ? Math.min(realDpr, CFG.dprCap) : realDpr; },
      set: function () {}
    });
  } catch (e) {}

  // auto mode starts where it settled last time on this phone (CFG.start, learned
  // by the app) so it doesn't spend the first seconds of every game stuttering down
  var scale = clamp(CFG.dynamic ? (CFG.start || 1) : CFG.manual);

  function cap() { return Math.max(MIN, Math.min(1, CFG.dynamic ? 1 : CFG.manual, CFG.thermalCap)); }
  function clamp(s) { return Math.max(MIN, Math.min(cap(), s)); }

  // ------------------------------------------------------------- site fixes
  // the game box is min-height:100vh with the canvas at height:100% of it, which
  // resolves to auto: the canvas height then comes from its aspect ratio and in
  // landscape ends up taller than the screen, so the page scrolls under your
  // camera swipes. pin the game box to the screen instead.
  if (window.top === window) {
    var css = document.createElement('style');
    css.textContent =
      '.test-game-canvas-wrap{position:fixed!important;inset:0!important;width:auto!important;' +
      'height:auto!important;min-height:0!important;z-index:1;background:#000!important}' +
      '.test-game-canvas{height:100%!important;touch-action:none}' +
      'html:has(.test-game-canvas-wrap),html:has(.test-game-canvas-wrap) body' +
      '{overflow:hidden!important;overscroll-behavior:none!important}';
    // at document start there may be no <html> element yet
    var put = function () {
      var root = document.head || document.documentElement;
      if (!root) return false;
      root.appendChild(css);
      return true;
    };
    if (!put()) {
      var mo = new MutationObserver(function () { if (put()) mo.disconnect(); });
      mo.observe(document, { childList: true, subtree: true });
    }
  }

  // -------------------------------------------------------------- viewport
  // the site's viewport tag allows zoom. when the app rotates from landscape
  // (game) back to portrait, the webview sometimes keeps the landscape zoom and
  // the page ends up wider than the screen. lock the scale at 1.
  if (window.top === window) {
    var VP = 'width=device-width, initial-scale=1, minimum-scale=1, maximum-scale=1, user-scalable=no';
    var fixViewport = function () {
      var head = document.head;
      if (!head) return false;
      var metas = document.querySelectorAll('meta[name="viewport"]');
      if (!metas.length) {
        var m = document.createElement('meta');
        m.name = 'viewport';
        m.content = VP;
        head.appendChild(m);
      }
      for (var i = 0; i < metas.length; i++) if (metas[i].content !== VP) metas[i].content = VP;
      return true;
    };
    var vpObs = new MutationObserver(function () { if (fixViewport()) vpObs.disconnect(); });
    if (!fixViewport()) vpObs.observe(document, { childList: true, subtree: true });
    // the site's own <meta> may be parsed after <head> appears: check once more
    document.addEventListener('DOMContentLoaded', fixViewport);
  }

  // ------------------------------------------------------------ orientation
  // every game (games, builder games, test worlds) renders the same game page.
  // builder studio is landscape too. tell the app: landscape there, portrait elsewhere
  if (window.top === window) {
    var inGame = null, modeTimer = 0;
    var checkMode = function () {
      modeTimer = 0;
      var g = !!document.querySelector('.test-game-page') || /^\/builder-studio(\/|$)/.test(location.pathname);
      if (g === inGame) return;
      inGame = g;
      var n = window.dbxNative;
      if (n && n.postMessage) n.postMessage(JSON.stringify({ mode: g ? 'game' : 'page' }));
    };
    var watch = function () {
      if (!document.documentElement) return false;
      new MutationObserver(function () { if (!modeTimer) modeTimer = setTimeout(checkMode, 150); })
        .observe(document.documentElement, { childList: true, subtree: true });
      checkMode();
      return true;
    };
    if (!watch()) document.addEventListener('DOMContentLoaded', watch);
  }

  // ------------------------------------------------------------ multitouch
  // the game's camera listens to pointermove/pointerup on window and doesn't
  // check which finger it is, so the joystick finger's moves (bubbling up from
  // the joystick) scramble the look, and lifting it stops the look. while a
  // finger is dragging on the 3d canvas, window-level move/up/cancel listeners
  // only hear that finger. element listeners (joystick, buttons) are untouched.
  var lookPointer = null;
  var addEL = EventTarget.prototype.addEventListener;
  var removeEL = EventTarget.prototype.removeEventListener;
  addEL.call(window, 'pointerdown', function (e) {
    if (e.pointerType === 'touch' && e.target instanceof HTMLCanvasElement && managed.has(e.target)) lookPointer = e.pointerId;
  }, true);
  function endLook(e) { if (e.pointerId === lookPointer) setTimeout(function () { if (lookPointer === e.pointerId) lookPointer = null; }, 0); }
  addEL.call(window, 'pointerup', endLook, true);
  addEL.call(window, 'pointercancel', endLook, true);

  var FILTERED = { pointermove: 1, pointerup: 1, pointercancel: 1 };
  var wrapped = new WeakMap(); // listener -> wrapper
  function wrap(fn) {
    var w = wrapped.get(fn);
    if (!w) {
      w = function (e) {
        if (lookPointer !== null && e.pointerType === 'touch' && e.pointerId !== lookPointer) return;
        return fn.call(this, e);
      };
      wrapped.set(fn, w);
    }
    return w;
  }
  EventTarget.prototype.addEventListener = function (type, fn, opts) {
    if ((this === window || this === document) && FILTERED[type] && typeof fn === 'function') fn = wrap(fn);
    return addEL.call(this, type, fn, opts);
  };
  EventTarget.prototype.removeEventListener = function (type, fn, opts) {
    if ((this === window || this === document) && FILTERED[type] && typeof fn === 'function' && wrapped.has(fn)) fn = wrapped.get(fn);
    return removeEL.call(this, type, fn, opts);
  };

  // ---------------------------------------------------------------- canvas size
  var CP = HTMLCanvasElement.prototype;
  var wDesc = Object.getOwnPropertyDescriptor(CP, 'width');
  var hDesc = Object.getOwnPropertyDescriptor(CP, 'height');
  var getContext = CP.getContext;
  var managed = new WeakMap();   // canvas -> state
  var list = [];                 // WeakRef<canvas>

  function realW(c) { return wDesc.get.call(c); }
  function realH(c) { return hDesc.get.call(c); }

  // we may only shrink the backing store if the on-screen size will not follow it.
  // that's true when css pins the size (inline px, stylesheet %, etc). when the
  // size is "auto" we pin it ourselves with inline px equal to the logical size.
  function checkStyle(c, st) {
    if (st.ok) return true;
    if (!c.isConnected) return false;
    var cs = getComputedStyle(c);
    if (cs.display === 'none') return false;
    // find out which css dimensions actually follow the backing size: nudge it
    // and look. a matching size alone isn't proof (css width:100% + width =
    // clientWidth matches too, and pinning that freezes the layout)
    var w0 = realW(c), h0 = realH(c), r0 = c.getBoundingClientRect();
    wDesc.set.call(c, w0 + 7);
    var r1 = c.getBoundingClientRect();
    wDesc.set.call(c, w0);
    hDesc.set.call(c, h0 + 7);
    var r2 = c.getBoundingClientRect();
    hDesc.set.call(c, h0);
    var autoW = Math.abs(r1.width - r0.width) > 0.5 || Math.abs(r2.width - r0.width) > 0.5;
    var autoH = Math.abs(r1.height - r0.height) > 0.5 || Math.abs(r2.height - r0.height) > 0.5;
    if (autoW && autoH) {
      // fully intrinsic: on-screen size = backing size, so pin it in px
      c.style.width = st.lw + 'px'; st.ownW = true;
      c.style.height = st.lh + 'px'; st.ownH = true;
    } else if (autoW || autoH) {
      // one side comes from the aspect ratio: keep the page's ratio exactly
      // (our scaled backing store would only round to it)
      c.style.aspectRatio = st.lw + ' / ' + st.lh; st.ownAR = true;
    }
    st.ok = true;
    return true;
  }

  // with the upscaler the page renders into our offscreen target at render size
  // and the canvas itself holds the sharpened output, up to 1.5x the page's size
  // (toward real screen pixels; 1.5x keeps the pass cheap). the canvas size then doesn't change with the scale.
  function outFactor() {
    var pageDpr = CFG.dprCap > 0 ? Math.min(realDpr, CFG.dprCap) : realDpr;
    return Math.max(1, Math.min(1.5, realDpr / pageDpr));
  }

  function applySize(c, st) {
    var ok = checkStyle(c, st);
    var s = ok ? scale : 1;
    var rw = Math.max(1, Math.round(st.lw * s)), rh = Math.max(1, Math.round(st.lh * s));
    var f = outFactor();
    var up = ok && st.gl2 && !st.lost && CFG.upscale && !CFG.msaa && !(s >= 0.999 && f === 1);
    var ow = up ? Math.max(1, Math.round(st.lw * f)) : rw;
    var oh = up ? Math.max(1, Math.round(st.lh * f)) : rh;
    if (realW(c) !== ow) wDesc.set.call(c, ow);
    if (realH(c) !== oh) hDesc.set.call(c, oh);
    st.sx = rw / Math.max(1, st.lw);
    st.sy = rh / Math.max(1, st.lh);
    st.rw = rw; st.rh = rh; st.ow = ow; st.oh = oh;
    if (up) { try { up = ensureTarget(st); if (!up) log('target: framebuffer incomplete ' + rw + 'x' + rh); } catch (e) { up = false; log('target: ' + (e && e.message || e)); } }
    if (!up) releaseTarget(st);
    if (up !== st.up) {
      st.up = up;
      if (up) st.checks = 20;
      log('upscaler ' + (up ? 'on' : 'off') + ': logical ' + st.lw + 'x' + st.lh + ' render ' + rw + 'x' + rh +
          ' out ' + ow + 'x' + oh + ' f=' + f.toFixed(2) + ' scale=' + s.toFixed(2) + (up ? '' : ' (ok=' + ok + ' gl2=' + st.gl2 + ' cfg=' + CFG.upscale + ')'));
      if (!up && (realW(c) !== rw || realH(c) !== rh)) { wDesc.set.call(c, rw); hDesc.set.call(c, rh); st.ow = rw; st.oh = rh; }
    }
  }

  function manage(c, ctx) {
    var st = { lw: realW(c), lh: realH(c), sx: 1, sy: 1, ok: false, ownW: false, ownH: false, ownAR: false, ctx: ctx,
               gl2: !!(window.WebGL2RenderingContext && ctx instanceof WebGL2RenderingContext), up: false, tgt: null, lost: false };
    c.addEventListener('webglcontextlost', function () { log('context lost'); st.lost = true; st.tgt = null; st.up = false; });
    c.addEventListener('webglcontextrestored', function () { st.lost = false; st.progs = null; st.vao = null; markDirty(); });
    managed.set(c, st);
    list.push(new WeakRef(c));
    try {
      var ri = ctx.getExtension('WEBGL_debug_renderer_info');
      var at = ctx.getContextAttributes() || {};
      log('context ' + (st.gl2 ? 'webgl2' : 'webgl1') + ' ' + (ri ? ctx.getParameter(ri.UNMASKED_RENDERER_WEBGL) : ctx.getParameter(ctx.RENDERER)) +
          ' | aa=' + at.antialias + ' alpha=' + at.alpha + ' depth=' + at.depth + ' stencil=' + at.stencil + ' pdb=' + at.preserveDrawingBuffer +
          ' | dpr real ' + realDpr + ' page ' + window.devicePixelRatio + ' | ' + location.pathname);
    } catch (e) {}
    applySize(c, st);
  }

  Object.defineProperty(CP, 'width', {
    configurable: true, enumerable: true,
    get: function () { var st = managed.get(this); return st ? st.lw : wDesc.get.call(this); },
    set: function (v) {
      var st = managed.get(this);
      if (!st) return wDesc.set.call(this, v);
      st.lw = v >>> 0;
      if (st.ownW) this.style.width = st.lw + 'px';
      if (st.ownAR) this.style.aspectRatio = st.lw + ' / ' + (st.lh || 1);
      applySize(this, st);
      resync(st);
    }
  });
  Object.defineProperty(CP, 'height', {
    configurable: true, enumerable: true,
    get: function () { var st = managed.get(this); return st ? st.lh : hDesc.get.call(this); },
    set: function (v) {
      var st = managed.get(this);
      if (!st) return hDesc.set.call(this, v);
      st.lh = v >>> 0;
      if (st.ownH) this.style.height = st.lh + 'px';
      if (st.ownAR) this.style.aspectRatio = (st.lw || 1) + ' / ' + st.lh;
      applySize(this, st);
      resync(st);
    }
  });

  CP.getContext = function (type, attrs) {
    var ctx;
    if (typeof type === 'string' && type.indexOf('webgl') !== -1) {
      var a = {};
      if (attrs) for (var k in attrs) a[k] = attrs[k];
      if (!CFG.msaa) a.antialias = false;   // msaa costs a lot on mobile gpus
      a.powerPreference = 'high-performance';
      ctx = getContext.call(this, type, a);
    } else {
      ctx = getContext.apply(this, arguments);
    }
    if (ctx && typeof type === 'string' && type.indexOf('webgl') !== -1 && !managed.has(this)) {
      try { manage(this, ctx); } catch (e) {}
    }
    return ctx;
  };

  // ------------------------------------------------------------- gl viewport
  var glState = new WeakMap(); // ctx -> { drawFb, vp, sc, drew }
  function gs(ctx) {
    var s = glState.get(ctx);
    if (!s) { s = { drawFb: null, vp: null, sc: null, drew: false }; glState.set(ctx, s); }
    return s;
  }
  var patched = [];
  var GL2 = null;  // original webgl2 functions, used by the upscaler

  function stFor(ctx) { var c = ctx.canvas; return c && managed.get(c); }

  [window.WebGLRenderingContext, window.WebGL2RenderingContext].forEach(function (C) {
    if (!C) return;
    var P = C.prototype, vp = P.viewport, sc = P.scissor, bf = P.bindFramebuffer;
    var isGL2 = C === window.WebGL2RenderingContext;
    var entry = { C: C, vp: vp, sc: sc, bf: bf, gl2: isGL2, drawArrays: P.drawArrays };
    patched.push(entry);
    if (isGL2) GL2 = entry;

    function put(ctx, fn, a, s) {
      var cst = stFor(ctx);
      if (!a) return;
      if (!cst || s.drawFb !== null || (cst.sx === 1 && cst.sy === 1)) return fn.call(ctx, a[0], a[1], a[2], a[3]);
      var x0 = Math.round(a[0] * cst.sx), y0 = Math.round(a[1] * cst.sy);
      fn.call(ctx, x0, y0, Math.round((a[0] + a[2]) * cst.sx) - x0, Math.round((a[1] + a[3]) * cst.sy) - y0);
    }
    entry.put = put;

    P.viewport = function (x, y, w, h) { var s = gs(this); s.vp = [x, y, w, h]; put(this, vp, s.vp, s); };
    P.scissor = function (x, y, w, h) { var s = gs(this); s.sc = [x, y, w, h]; put(this, sc, s.sc, s); };
    P.bindFramebuffer = function (target, fb) {
      var real = fb;
      if (!fb) { var cst = stFor(this); if (cst && cst.up && cst.tgt) real = cst.tgt.fbo; }
      var r = bf.call(this, target, real);
      if (target === this.FRAMEBUFFER || (isGL2 && target === this.DRAW_FRAMEBUFFER)) {
        var s = gs(this), was = s.drawFb === null;
        s.drawFb = fb || null;
        // viewport/scissor are context state, not framebuffer state: re-issue them
        // when switching between the (scaled) default framebuffer and a render target
        if (was !== (s.drawFb === null) && stFor(this)) { put(this, vp, s.vp, s); put(this, sc, s.sc, s); }
      }
      return r;
    };
    // remember whether the page drew to its "screen" this frame (then we present)
    ['clear', 'drawArrays', 'drawElements', 'drawArraysInstanced', 'drawElementsInstanced', 'drawRangeElements'].forEach(function (name) {
      var orig = P[name];
      if (!orig) return;
      P[name] = function () {
        var s = glState.get(this);
        if (!s) s = gs(this);
        if (s.drawFb === null) s.drew = true;
        return orig.apply(this, arguments);
      };
    });
  });

  function resync(cst) {
    var ctx = cst.ctx, s = glState.get(ctx) || gs(ctx);
    for (var i = 0; i < patched.length; i++) {
      if (ctx instanceof patched[i].C) {
        var p = patched[i];
        if (s.drawFb === null) {
          // point the page's "screen" at the right place: our target or the canvas
          p.bf.call(ctx, ctx.FRAMEBUFFER, cst.up && cst.tgt ? cst.tgt.fbo : null);
          p.put(ctx, p.vp, s.vp, s);
          p.put(ctx, p.sc, s.sc, s);
        }
        return;
      }
    }
  }

  // ---------------------------------------------------------------- upscaler
  // one pass, in the spirit of amd fidelityfx cas: bilinear upscale plus
  // contrast-adaptive sharpening from the 4 neighbours one source texel away.
  // sharpening is strong in flat areas and backs off near hard edges, so it
  // brings back detail without ringing. webgl2 only (webgl1 keeps plain scaling)
  // a real vertex buffer (not gl_VertexID with no attributes): some mobile
  // drivers silently draw nothing when no vertex attribute is enabled
  var VS = '#version 300 es\nin vec2 p;void main(){gl_Position=vec4(p,0.0,1.0);}';
  // written plainly (one declaration per line, unique names, no shadowing):
  // the first compact version compiled fine on adreno 615 but sampled black
  var FS_HEAD = '#version 300 es\n' +
    'precision highp float;\n' +
    'precision highp sampler2D;\n' +
    'uniform sampler2D uTex;\n' +
    'uniform vec2 uPx;\n' +
    'uniform vec2 uOut;\n' +
    'uniform float uSharp;\n' +
    'out vec4 fragColor;\n';
  // 5-tap catmull-rom (bicubic, corners dropped): sharp base upscale
  var FS_BICUBIC = 'vec3 bicubic(vec2 uv) {\n' +
    '  vec2 pos = uv / uPx;\n' +
    '  vec2 tc = floor(pos - 0.5) + 0.5;\n' +
    '  vec2 f = pos - tc;\n' +
    '  vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));\n' +
    '  vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);\n' +
    '  vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));\n' +
    '  vec2 w3 = f * f * (-0.5 + 0.5 * f);\n' +
    '  vec2 w12 = w1 + w2;\n' +
    '  vec2 tc12 = (tc + w2 / w12) * uPx;\n' +
    '  vec2 tc0 = (tc - 1.0) * uPx;\n' +
    '  vec2 tc3 = (tc + 2.0) * uPx;\n' +
    '  float wa = w12.x * w0.y;\n' +
    '  float wb = w0.x * w12.y;\n' +
    '  float wc = w12.x * w12.y;\n' +
    '  float wd = w3.x * w12.y;\n' +
    '  float we = w12.x * w3.y;\n' +
    '  vec3 sum = texture(uTex, vec2(tc12.x, tc0.y)).rgb * wa;\n' +
    '  sum += texture(uTex, vec2(tc0.x, tc12.y)).rgb * wb;\n' +
    '  sum += texture(uTex, tc12).rgb * wc;\n' +
    '  sum += texture(uTex, vec2(tc3.x, tc12.y)).rgb * wd;\n' +
    '  sum += texture(uTex, vec2(tc12.x, tc3.y)).rgb * we;\n' +
    '  return clamp(sum / (wa + wb + wc + wd + we), 0.0, 1.0);\n' +
    '}\n';
  // contrast-adaptive sharpening (amd cas style): strong in flat areas,
  // backs off near hard edges so there's no ringing
  var FS_CAS = 'vec3 cas(vec3 base, vec2 uv) {\n' +
    '  vec3 nN = texture(uTex, uv + vec2(0.0, uPx.y)).rgb;\n' +
    '  vec3 nS = texture(uTex, uv - vec2(0.0, uPx.y)).rgb;\n' +
    '  vec3 nE = texture(uTex, uv + vec2(uPx.x, 0.0)).rgb;\n' +
    '  vec3 nW = texture(uTex, uv - vec2(uPx.x, 0.0)).rgb;\n' +
    '  vec3 lo = min(base, min(min(nN, nS), min(nE, nW)));\n' +
    '  vec3 hi = max(base, max(max(nN, nS), max(nE, nW)));\n' +
    '  vec3 amp = clamp(min(lo, vec3(1.0) - hi) / max(hi, vec3(0.0001)), 0.0, 1.0);\n' +
    '  amp = sqrt(amp);\n' +
    '  vec3 wgt = -amp / mix(8.0, 5.0, uSharp);\n' +
    '  vec3 res = (base + (nN + nS + nE + nW) * wgt) / (vec3(1.0) + 4.0 * wgt);\n' +
    '  return clamp(res, 0.0, 1.0);\n' +
    '}\n';
  // fxaa-style edge smoothing run on the low-res frame while upscaling: finds the
  // edge direction from the 4 diagonal neighbours (one source texel away) and
  // blends along it, so stair steps turn into smooth slopes instead of getting
  // blown up into big blocks. flat areas pass through untouched
  var FS_SMOOTH = 'const vec3 LUMA = vec3(0.299, 0.587, 0.114);\n' +
    'vec3 smoothEdges(vec2 uv) {\n' +
    '  vec3 cNW = texture(uTex, uv + vec2(-1.0, -1.0) * uPx).rgb;\n' +
    '  vec3 cNE = texture(uTex, uv + vec2(1.0, -1.0) * uPx).rgb;\n' +
    '  vec3 cSW = texture(uTex, uv + vec2(-1.0, 1.0) * uPx).rgb;\n' +
    '  vec3 cSE = texture(uTex, uv + vec2(1.0, 1.0) * uPx).rgb;\n' +
    '  vec3 cM = texture(uTex, uv).rgb;\n' +
    '  float lNW = dot(cNW, LUMA);\n' +
    '  float lNE = dot(cNE, LUMA);\n' +
    '  float lSW = dot(cSW, LUMA);\n' +
    '  float lSE = dot(cSE, LUMA);\n' +
    '  float lM = dot(cM, LUMA);\n' +
    '  float lMin = min(lM, min(min(lNW, lNE), min(lSW, lSE)));\n' +
    '  float lMax = max(lM, max(max(lNW, lNE), max(lSW, lSE)));\n' +
    '  if (lMax - lMin < max(0.0312, lMax * 0.125)) return cM;\n' +
    '  vec2 dir = vec2(-((lNW + lNE) - (lSW + lSE)), (lNW + lSW) - (lNE + lSE));\n' +
    '  float reduce = max((lNW + lNE + lSW + lSE) * 0.03125, 0.0078125);\n' +
    '  float rcpMin = 1.0 / (min(abs(dir.x), abs(dir.y)) + reduce);\n' +
    '  dir = clamp(dir * rcpMin, vec2(-8.0), vec2(8.0)) * uPx;\n' +
    '  vec3 cA = 0.5 * (texture(uTex, uv + dir * (1.0 / 3.0 - 0.5)).rgb + texture(uTex, uv + dir * (2.0 / 3.0 - 0.5)).rgb);\n' +
    '  vec3 cB = cA * 0.5 + 0.25 * (texture(uTex, uv - dir * 0.5).rgb + texture(uTex, uv + dir * 0.5).rgb);\n' +
    '  float lB = dot(cB, LUMA);\n' +
    '  if (lB < lMin || lB > lMax) return cA;\n' +
    '  return cB;\n' +
    '}\n';
  function fsMain(body) { return 'void main() {\n  vec2 uv = gl_FragCoord.xy / uOut;\n' + body + '}\n'; }
  var FS = {
    smooth: FS_HEAD + FS_SMOOTH + fsMain('  fragColor = vec4(smoothEdges(uv), 1.0);\n'),
    sharp: FS_HEAD + FS_BICUBIC + FS_CAS + fsMain('  fragColor = vec4(cas(bicubic(uv), uv), 1.0);\n'),
    lite: FS_HEAD + FS_CAS + fsMain('  fragColor = vec4(cas(texture(uTex, uv).rgb, uv), 1.0);\n'),
    bicubic: FS_HEAD + FS_BICUBIC + fsMain('  fragColor = vec4(bicubic(uv), 1.0);\n'),
    plain: FS_HEAD + fsMain('  fragColor = vec4(texture(uTex, uv).rgb, 1.0);\n')
  };

  // tried in order until one reaches the screen; the log and overlay say which.
  // copy = blit the page's frame into a second texture first
  // (sharp = bicubic + cas is kept but unused: at low res it sharpens the stair steps)
  var VARIANTS = [
    { name: 'smooth', fs: 'smooth' }, { name: 'plain', fs: 'plain' },
    { name: 'copy+smooth', fs: 'smooth', copy: true }, { name: 'copy+plain', fs: 'plain', copy: true }
  ];
  var VKEY = 'dbx_up_variant_v4';
  var fsrVariant = 0;
  try { var sv = +localStorage.getItem(VKEY); if (sv > 0 && sv < VARIANTS.length) fsrVariant = sv; } catch (e) {}

  function program(gl, st) {
    var key = VARIANTS[st.variant].fs;
    st.progs = st.progs || {};
    if (st.progs[key]) return st.progs[key];
    function sh(type, src) {
      var x = gl.createShader(type); gl.shaderSource(x, src); gl.compileShader(x);
      if (!gl.getShaderParameter(x, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(x));
      return x;
    }
    var p = gl.createProgram();
    gl.attachShader(p, sh(gl.VERTEX_SHADER, VS));
    gl.attachShader(p, sh(gl.FRAGMENT_SHADER, FS[key]));
    gl.bindAttribLocation(p, 0, 'p');
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    // fullscreen triangle in its own vao (shared by both programs); restore the page's bindings
    if (!st.vao) {
      var prevVao = gl.getParameter(gl.VERTEX_ARRAY_BINDING), prevBuf = gl.getParameter(gl.ARRAY_BUFFER_BINDING);
      var vao = gl.createVertexArray(), buf = gl.createBuffer();
      gl.bindVertexArray(vao);
      gl.bindBuffer(gl.ARRAY_BUFFER, buf);
      gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
      gl.enableVertexAttribArray(0);
      gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
      gl.bindVertexArray(prevVao);
      gl.bindBuffer(gl.ARRAY_BUFFER, prevBuf);
      st.vao = vao;
    }
    return (st.progs[key] = { p: p, vao: st.vao, t: gl.getUniformLocation(p, 'uTex'), px: gl.getUniformLocation(p, 'uPx'),
                os: gl.getUniformLocation(p, 'uOut'), sh: gl.getUniformLocation(p, 'uSharp') });
  }

  // offscreen target the page renders into (color texture + depth/stencil)
  function ensureTarget(st) {
    var gl = st.ctx;
    if (gl.isContextLost()) return false;
    var t = st.tgt;
    if (t && t.w === st.rw && t.h === st.rh) return true;
    var prevTex = gl.getParameter(gl.TEXTURE_BINDING_2D), prevRb = gl.getParameter(gl.RENDERBUFFER_BINDING);
    var prevDraw = gl.getParameter(gl.DRAW_FRAMEBUFFER_BINDING), prevRead = gl.getParameter(gl.READ_FRAMEBUFFER_BINDING);
    if (!t) {
      t = { fbo: gl.createFramebuffer(), tex: gl.createTexture(), rb: gl.createRenderbuffer(), w: 0, h: 0 };
      gl.bindTexture(gl.TEXTURE_2D, t.tex);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    }
    gl.bindTexture(gl.TEXTURE_2D, t.tex);
    var prevUnpack = gl.getParameter(gl.PIXEL_UNPACK_BUFFER_BINDING);
    if (prevUnpack) gl.bindBuffer(gl.PIXEL_UNPACK_BUFFER, null);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, st.rw, st.rh, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
    if (prevUnpack) gl.bindBuffer(gl.PIXEL_UNPACK_BUFFER, prevUnpack);
    gl.bindRenderbuffer(gl.RENDERBUFFER, t.rb);
    gl.renderbufferStorage(gl.RENDERBUFFER, gl.DEPTH24_STENCIL8, st.rw, st.rh);
    GL2.bf.call(gl, gl.FRAMEBUFFER, t.fbo);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t.tex, 0);
    gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_STENCIL_ATTACHMENT, gl.RENDERBUFFER, t.rb);
    var okFb = gl.checkFramebufferStatus(gl.FRAMEBUFFER) === gl.FRAMEBUFFER_COMPLETE;
    GL2.bf.call(gl, gl.DRAW_FRAMEBUFFER, prevDraw);
    GL2.bf.call(gl, gl.READ_FRAMEBUFFER, prevRead);
    gl.bindTexture(gl.TEXTURE_2D, prevTex);
    gl.bindRenderbuffer(gl.RENDERBUFFER, prevRb);
    t.w = st.rw; t.h = st.rh;
    st.tgt = t;
    if (!okFb) { releaseTarget(st); return false; }
    return true;
  }

  // second texture the page's frame gets blitted into (fallback variants 2 and 3)
  function ensureCopy(gl, t) {
    if (t.cfbo && t.cw === t.w && t.ch === t.h) return;
    var prevTex = gl.getParameter(gl.TEXTURE_BINDING_2D), prevDraw = gl.getParameter(gl.DRAW_FRAMEBUFFER_BINDING);
    if (!t.cfbo) {
      t.cfbo = gl.createFramebuffer(); t.ctex = gl.createTexture();
      gl.bindTexture(gl.TEXTURE_2D, t.ctex);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    }
    gl.bindTexture(gl.TEXTURE_2D, t.ctex);
    var prevUnpack = gl.getParameter(gl.PIXEL_UNPACK_BUFFER_BINDING);
    if (prevUnpack) gl.bindBuffer(gl.PIXEL_UNPACK_BUFFER, null);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, t.w, t.h, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
    if (prevUnpack) gl.bindBuffer(gl.PIXEL_UNPACK_BUFFER, prevUnpack);
    GL2.bf.call(gl, gl.DRAW_FRAMEBUFFER, t.cfbo);
    gl.framebufferTexture2D(gl.DRAW_FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t.ctex, 0);
    GL2.bf.call(gl, gl.DRAW_FRAMEBUFFER, prevDraw);
    gl.bindTexture(gl.TEXTURE_2D, prevTex);
    t.cw = t.w; t.ch = t.h;
  }

  function releaseTarget(st) {
    var t = st.tgt;
    if (!t) return;
    st.tgt = null;
    var gl = st.ctx;
    if (gl.isContextLost()) return;
    gl.deleteFramebuffer(t.fbo); gl.deleteTexture(t.tex); gl.deleteRenderbuffer(t.rb);
    if (t.cfbo) { gl.deleteFramebuffer(t.cfbo); gl.deleteTexture(t.ctex); }
  }

  // draw the page's frame from our target onto the canvas, upscaled + sharpened.
  // saves and restores every bit of gl state it touches
  function present(st) {
    var gl = st.ctx, t = st.tgt;
    if (!t || gl.isContextLost()) return;
    if (st.variant === undefined) st.variant = fsrVariant;
    var pr = program(gl, st), copy = !!VARIANTS[st.variant].copy;
    var prog = gl.getParameter(gl.CURRENT_PROGRAM), vao = gl.getParameter(gl.VERTEX_ARRAY_BINDING);
    var unit = gl.getParameter(gl.ACTIVE_TEXTURE);
    gl.activeTexture(gl.TEXTURE0);
    var tex0 = gl.getParameter(gl.TEXTURE_BINDING_2D), samp0 = gl.getParameter(gl.SAMPLER_BINDING);
    var drawFb = gl.getParameter(gl.DRAW_FRAMEBUFFER_BINDING), readFb = gl.getParameter(gl.READ_FRAMEBUFFER_BINDING);
    var view = gl.getParameter(gl.VIEWPORT);
    var mask = gl.getParameter(gl.COLOR_WRITEMASK);
    var caps = [gl.BLEND, gl.DEPTH_TEST, gl.CULL_FACE, gl.SCISSOR_TEST, gl.STENCIL_TEST, gl.RASTERIZER_DISCARD, gl.SAMPLE_ALPHA_TO_COVERAGE];
    var on = caps.map(function (c) { return gl.isEnabled(c); });
    var tfActive = gl.getParameter(gl.TRANSFORM_FEEDBACK_ACTIVE);
    if (tfActive) { gl.activeTexture(unit); return; }

    // self-check on the first frames: is the page really drawing into our target,
    // and does our pass really reach the screen? if not, switch ourselves off
    // instead of showing a black screen, and say why in the fps overlay
    var check = st.checks > 0, inT, inD, pT, pD;
    if (check) {
      st.checks--;
      pT = readRGBA(gl, t.fbo, t.w >> 1, t.h >> 1);
      pD = readRGBA(gl, null, st.ow >> 1, st.oh >> 1);
      inT = pT[0] + pT[1] + pT[2]; inD = pD[0] + pD[1] + pD[2];
    }

    if (check) gl.getError(); // start the check with a clean error state
    caps.forEach(function (c, i) { if (on[i]) gl.disable(c); });
    gl.colorMask(true, true, true, true);
    // unbind our target completely while sampling its texture: some mobile
    // drivers treat a texture attached to the bound read framebuffer as a
    // feedback loop and drop the draw
    var src = t.tex;
    if (copy) {
      ensureCopy(gl, t);
      GL2.bf.call(gl, gl.READ_FRAMEBUFFER, t.fbo);
      GL2.bf.call(gl, gl.DRAW_FRAMEBUFFER, t.cfbo);
      gl.blitFramebuffer(0, 0, t.w, t.h, 0, 0, t.w, t.h, gl.COLOR_BUFFER_BIT, gl.NEAREST);
      src = t.ctex;
    }
    GL2.bf.call(gl, gl.FRAMEBUFFER, null);
    GL2.vp.call(gl, 0, 0, st.ow, st.oh);
    gl.useProgram(pr.p);
    gl.bindVertexArray(pr.vao);
    gl.bindTexture(gl.TEXTURE_2D, src);
    var e0 = check ? gl.getError() : 0;
    if (samp0) gl.bindSampler(0, null);
    gl.uniform1i(pr.t, 0);
    gl.uniform2f(pr.px, 1 / t.w, 1 / t.h);
    gl.uniform2f(pr.os, st.ow, st.oh);
    // the app does not always send sharp: never hand the shader NaN (it divides by it)
    var shp = +CFG.sharp; gl.uniform1f(pr.sh, shp >= 0 && shp <= 1 ? shp : 0.8);
    GL2.drawArrays.call(gl, gl.TRIANGLES, 0, 3);
    var drawErr = check ? gl.getError() : 0;

    if (samp0) gl.bindSampler(0, samp0);
    gl.bindTexture(gl.TEXTURE_2D, tex0);
    gl.activeTexture(unit);
    gl.bindVertexArray(vao);
    gl.useProgram(prog);
    GL2.vp.call(gl, view[0], view[1], view[2], view[3]);
    GL2.bf.call(gl, gl.DRAW_FRAMEBUFFER, drawFb);
    GL2.bf.call(gl, gl.READ_FRAMEBUFFER, readFb);
    gl.colorMask(mask[0], mask[1], mask[2], mask[3]);
    caps.forEach(function (c, i) { if (on[i]) gl.enable(c); });
    var eRestore = check ? gl.getError() : 0;

    if (check) {
      var pO = readRGBA(gl, null, st.ow >> 1, st.oh >> 1);
      var out = pO[0] + pO[1] + pO[2];
      var err = gl.getError();
      var c0 = gl.canvas;
      log('check ' + (20 - st.checks) + ' [' + VARIANTS[st.variant].name + ']: target ' + pT.join(',') + ' screen before ' + pD.join(',') + ' after ' + pO.join(',') +
          ' | errs setup ' + e0 + ' draw ' + drawErr + ' restore ' + eRestore + ' read ' + err + ' | tgt ' + t.w + 'x' + t.h + ' out ' + st.ow + 'x' + st.oh +
          ' canvas ' + realW(c0) + 'x' + realH(c0) + ' dbuf ' + gl.drawingBufferWidth + 'x' + gl.drawingBufferHeight +
          ' | fb ' + drawFb + '/' + readFb + ' vp ' + Array.prototype.join.call(view, ',') + ' mask ' + mask.join(','));
      var bad = e0 || drawErr || (inT > 0 && out === 0);
      if (inD > 0 && inT === 0) fsrFail('page drew to screen');
      else if (bad && st.variant < VARIANTS.length - 1) {
        st.variant++; st.checks = 20;
        log('trying fallback: ' + VARIANTS[st.variant].name);
      }
      else if (e0 || drawErr) fsrFail('draw error ' + (e0 || drawErr));
      else if (inT > 0 && out === 0) fsrFail('pass drew nothing');
      else if (inT > 0) {
        st.checks = 0; fsrVariant = st.variant;
        try { localStorage.setItem(VKEY, String(st.variant)); } catch (e) {}
        fsrState = st.variant ? 'smooth (' + VARIANTS[st.variant].name + ')' : 'smooth';
        log('fsr working: ' + VARIANTS[st.variant].name);
      }
    }
  }

  var fsrState = '';
  function fsrFail(why) {
    fsrState = 'smooth off: ' + why;
    log(fsrState);
    CFG.upscale = false;
    markDirty();
  }

  // sum of one pixel's rgb (0 = black), read from a framebuffer, bindings restored
  function readRGBA(gl, fb, x, y) {
    var prevRead = gl.getParameter(gl.READ_FRAMEBUFFER_BINDING), pack = gl.getParameter(gl.PIXEL_PACK_BUFFER_BINDING);
    if (pack) gl.bindBuffer(gl.PIXEL_PACK_BUFFER, null);
    GL2.bf.call(gl, gl.READ_FRAMEBUFFER, fb);
    var p = new Uint8Array(4);
    gl.readPixels(x, y, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, p);
    GL2.bf.call(gl, gl.READ_FRAMEBUFFER, prevRead);
    if (pack) gl.bindBuffer(gl.PIXEL_PACK_BUFFER, pack);
    return Array.prototype.slice.call(p);
  }

  function presentAll() {
    for (var i = 0; i < list.length; i++) {
      var c = list[i].deref();
      if (!c) continue;
      var st = managed.get(c), s = glState.get(st.ctx);
      if (!s || !s.drew) continue;
      s.drew = false;
      if (st.up) { try { present(st); } catch (e) { log('present threw: ' + (e && e.stack || e)); fsrFail(String(e && e.message || e).slice(0, 40)); } }
    }
  }

  // resizing a canvas wipes it. doing that right after the page drew its frame
  // shows a blank canvas (the page background) until the next frame, a visible
  // flash. so scale changes only mark the canvases dirty; the pump applies them
  // right before it runs the page's frame, which redraws immediately
  var dirty = false, dirtySince = 0;
  function markDirty() { if (!dirty) { dirty = true; dirtySince = performance.now(); } }
  function setScale(s) {
    s = Math.round(clamp(s) * 100) / 100;
    if (s === scale) return;
    scale = s;
    markDirty();
  }

  function applyPending() {
    dirty = false;
    var alive = [];
    for (var i = 0; i < list.length; i++) {
      var c = list[i].deref();
      if (!c) continue;
      alive.push(list[i]);
      var st = managed.get(c);
      applySize(c, st);
      resync(st);
    }
    list = alive;
  }

  // ------------------------------------------------- rAF pump, lock, fps, speed
  var raf = window.requestAnimationFrame.bind(window);
  var queue = [];              // [id, cb]
  var nextId = 1;
  var lastFlush = 0;
  var frames = 0, winStart = 0, fps = 0;
  var gameMs = 0, realMs = 0, speed = 1;
  var vsyncs = 0;
  var low = 0, high = 0;
  var probe = null;          // { fps, scale, t } right after a downscale step
  var holdDownUntil = 0;     // gpu isn't the bottleneck: don't trade quality for nothing
  var holdUpUntil = 0;       // last raise caused a drop: don't oscillate
  var lastRaise = 0;

  window.requestAnimationFrame = function (cb) {
    var id = nextId++;
    queue.push([id, cb]);
    return id;
  };
  window.cancelAnimationFrame = function (id) {
    for (var i = 0; i < queue.length; i++) if (queue[i][0] === id) { queue.splice(i, 1); return; }
  };

  function pump(now) {
    raf(pump);
    vsyncs++;
    if (queue.length) {
      // lock: only flush when a full lock interval has passed. the 3 ms slack
      // makes 30 on a 60 hz screen land on exactly every other vsync
      var interval = CFG.fpsLock > 0 ? 1000 / CFG.fpsLock : 0;
      if (!interval || !lastFlush || now - lastFlush >= interval - 3) {
        if (lastFlush) {
          var dt = now - lastFlush;
          if (dt < 1000) { realMs += dt; gameMs += Math.min(dt, MAX_STEP); }
        }
        lastFlush = now;
        frames++;
        if (dirty) applyPending();
        var q = queue;
        queue = [];
        for (var i = 0; i < q.length; i++) {
          try { q[i][1](now); } catch (e) { setTimeout(function (err) { throw err; }, 0, e); }
        }
        presentAll();
      }
    }
    // page isn't animating: nothing to sync with, apply after a short wait
    if (dirty && !queue.length && now - dirtySince > 300) applyPending();
    if (!winStart) winStart = now;
    var w = now - winStart;
    if (w >= 1000) {
      // pages that aren't animating (menus) don't count as slow
      var animating = frames > 0;
      fps = animating ? frames * 1000 / w : vsyncs * 1000 / w;
      speed = realMs > 0 ? gameMs / realMs : 1;
      frames = 0; vsyncs = 0; gameMs = 0; realMs = 0;
      winStart = now;
      if (animating && anyCanvas()) control(now);
      report();
    }
  }

  function control(now) {
    if (!CFG.dynamic) { setScale(CFG.manual); return; }
    if (scale > cap()) setScale(cap());

    // did the last downscale actually buy fps? if not we're cpu/js bound: undo it
    if (probe && now - probe.t > 1900) {
      if (fps < probe.fps + target() * 0.025 && fps < lowMark()) { setScale(probe.scale); holdDownUntil = now + 20000; }
      probe = null;
    }

    low = fps < lowMark() ? low + 1 : 0;
    high = fps >= highMark() ? high + 1 : 0;

    if (low >= 2 && scale > MIN && now > holdDownUntil && !probe) {
      if (now - lastRaise < 4000) holdUpUntil = now + 60000;
      var r = fps / target(), step = r < 0.67 ? 0.15 : r < 0.84 ? 0.1 : 0.05;
      probe = { fps: fps, scale: scale, t: now };
      setScale(scale - step);
      low = 0;
    } else if (high >= 8 && scale < cap() && now > holdUpUntil) {
      setScale(scale + 0.05);
      lastRaise = now;
      high = 0;
    }
  }

  // canvases created before they were attached to the dom run at full res until
  // we can see their css; pick them up once they are attached
  function anyCanvas() {
    var any = false;
    for (var i = 0; i < list.length; i++) {
      var c = list[i].deref();
      if (!c) continue;
      any = true;
      var st = managed.get(c);
      if (!st.ok && scale !== 1 && !dirty) { dirty = true; dirtySince = performance.now(); }
    }
    return any;
  }

  document.addEventListener('visibilitychange', function () {
    // throttled background frames must not count as "slow"
    frames = 0; vsyncs = 0; winStart = 0; lastFlush = 0; gameMs = 0; realMs = 0; low = 0; high = 0; probe = null;
  });

  function report() {
    if (!CFG.report || window.top !== window) return;
    var n = window.dbxNative;
    if (n && n.postMessage) n.postMessage(JSON.stringify({ fps: Math.round(fps * 10) / 10, scale: scale, speed: Math.round(speed * 100) / 100, fsr: fsrState }));
  }

  raf(pump);

  window.__dbx = {
    configure: function (c) {
      for (var k in c) CFG[k] = c[k];
      if (!CFG.dynamic) setScale(CFG.manual);
      else if (scale > cap()) setScale(cap());
      holdUpUntil = 0; holdDownUntil = 0; probe = null;
      markDirty();  // upscaler / sharpness may have changed
    },
    get fps() { return fps; },
    get scale() { return scale; },
    get speed() { return speed; },
    get target() { return target(); }
  };
})();
