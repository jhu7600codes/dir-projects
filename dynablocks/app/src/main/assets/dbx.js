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

  var CFG = /*DBX_CFG*/{ dynamic: true, manual: 1, start: 0, thermalCap: 1, report: true, fpsLock: 30, dprCap: 1, msaa: false, shadows: false }/*END*/;

  // debug log: lines go to the app (settings -> show log)
  function log(msg) {
    var line = (performance.now() / 1000).toFixed(2) + 's ' + msg;
    try { var n = window.dbxNative; if (n && n.postMessage) n.postMessage(JSON.stringify({ log: line })); } catch (e) {}
  }
  var errCount = 0;
  window.addEventListener('error', function (e) {
    if (errCount++ < 30) log('page error: ' + e.message + ' @' + String(e.filename || '').split('/').pop() + ':' + e.lineno);
  });
  log('script start ' + location.href + ' ua ' + navigator.userAgent.replace(/.*(Chrome\/[\d.]+).*/, '$1'));
  // login token bridge (native ui mode): the site keeps its login token in
  // localStorage. the app can hand it one (native log in) or wipe it (native
  // log out), and hears about the site's own log in / log out
  if (window.top === window) {
    var TK = 'dynablocks_token';
    var tokSend = function (ev) {
      try {
        var n = window.dbxNative;
        if (n && n.postMessage) n.postMessage(JSON.stringify({ token: localStorage.getItem(TK) || '', ev: ev }));
      } catch (e) {}
    };
    try {
      if (CFG.clearToken) localStorage.removeItem(TK);
      else if (CFG.token && localStorage.getItem(TK) !== CFG.token) localStorage.setItem(TK, CFG.token);
    } catch (e) {}
    var SP = Storage.prototype, setItem = SP.setItem, removeItem = SP.removeItem;
    SP.setItem = function (k) {
      var r = setItem.apply(this, arguments);
      if (k === TK && this === window.localStorage) tokSend('set');
      return r;
    };
    SP.removeItem = function (k) {
      var r = removeItem.apply(this, arguments);
      if (k === TK && this === window.localStorage) tokSend('remove');
      return r;
    };
    tokSend('init');
  }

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
      '{overflow:hidden!important;overscroll-behavior:none!important}' +
      // the site's own full screen button (added in the 2027 redesign): the app
      // is already fullscreen, and the button fights the app's immersive mode
      '.fullscreen-btn{display:none!important}';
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

  // -------------------------------------------------------------- shadows
  // the game's own shadows toggle isn't saved and starts on every join. three.js
  // objects set `castShadow` as a plain property, so an accessor on
  // Object.prototype catches every assignment: the real value is kept, but reads
  // say false while shadows are off. no light casts, so three skips the shadow
  // map pass entirely. read live, so the setting applies without a reload
  // (three rebuilds its shaders when the shadow-casting light count changes)
  var CS = typeof Symbol === 'function' ? Symbol('dbxCastShadow') : '__dbxCastShadow';
  try {
    Object.defineProperty(Object.prototype, 'castShadow', {
      configurable: true, enumerable: false,
      get: function () { return CFG.shadows ? !!this[CS] : false; },
      set: function (v) {
        if (this === Object.prototype) return;
        Object.defineProperty(this, CS, { value: v, writable: true, configurable: true, enumerable: false });
      }
    });
  } catch (e) {}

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

  function applySize(c, st) {
    var s = checkStyle(c, st) ? scale : 1;
    var w = Math.max(1, Math.round(st.lw * s)), h = Math.max(1, Math.round(st.lh * s));
    if (realW(c) !== w) wDesc.set.call(c, w);
    if (realH(c) !== h) hDesc.set.call(c, h);
    st.sx = w / Math.max(1, st.lw);
    st.sy = h / Math.max(1, st.lh);
  }

  function manage(c, ctx) {
    var st = { lw: realW(c), lh: realH(c), sx: 1, sy: 1, ok: false, ownW: false, ownH: false, ownAR: false, ctx: ctx };
    managed.set(c, st);
    list.push(new WeakRef(c));
    c.addEventListener('webglcontextlost', function () { log('context lost'); });
    try {
      var ri = ctx.getExtension('WEBGL_debug_renderer_info');
      var at = ctx.getContextAttributes() || {};
      log('context ' + (window.WebGL2RenderingContext && ctx instanceof WebGL2RenderingContext ? 'webgl2' : 'webgl1') + ' ' +
          (ri ? ctx.getParameter(ri.UNMASKED_RENDERER_WEBGL) : ctx.getParameter(ctx.RENDERER)) +
          ' | aa=' + at.antialias + ' | dpr real ' + realDpr + ' page ' + window.devicePixelRatio + ' | ' + location.pathname);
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
  var glState = new WeakMap(); // ctx -> { drawFb, vp, sc }
  function gs(ctx) {
    var s = glState.get(ctx);
    if (!s) { s = { drawFb: null, vp: null, sc: null }; glState.set(ctx, s); }
    return s;
  }
  var patched = [];

  [window.WebGLRenderingContext, window.WebGL2RenderingContext].forEach(function (C) {
    if (!C) return;
    var P = C.prototype, vp = P.viewport, sc = P.scissor, bf = P.bindFramebuffer;
    var isGL2 = C === window.WebGL2RenderingContext;
    patched.push({ C: C, vp: vp, sc: sc, bf: bf, gl2: isGL2 });

    function stFor(ctx) { var c = ctx.canvas; return c && managed.get(c); }

    function put(ctx, fn, a, s) {
      var cst = stFor(ctx);
      if (!a) return;
      if (!cst || s.drawFb !== null || (cst.sx === 1 && cst.sy === 1)) return fn.call(ctx, a[0], a[1], a[2], a[3]);
      var x0 = Math.round(a[0] * cst.sx), y0 = Math.round(a[1] * cst.sy);
      fn.call(ctx, x0, y0, Math.round((a[0] + a[2]) * cst.sx) - x0, Math.round((a[1] + a[3]) * cst.sy) - y0);
    }

    P.viewport = function (x, y, w, h) { var s = gs(this); s.vp = [x, y, w, h]; put(this, vp, s.vp, s); };
    P.scissor = function (x, y, w, h) { var s = gs(this); s.sc = [x, y, w, h]; put(this, sc, s.sc, s); };
    P.bindFramebuffer = function (target, fb) {
      var r = bf.call(this, target, fb);
      if (target === this.FRAMEBUFFER || (isGL2 && target === this.DRAW_FRAMEBUFFER)) {
        var s = gs(this), was = s.drawFb === null;
        s.drawFb = fb || null;
        // viewport/scissor are context state, not framebuffer state: re-issue them
        // when switching between the (scaled) default framebuffer and a render target
        if (was !== (s.drawFb === null) && stFor(this)) { put(this, vp, s.vp, s); put(this, sc, s.sc, s); }
      }
      return r;
    };
  });

  function resync(cst) {
    var ctx = cst.ctx, s = glState.get(ctx);
    if (!s) return;
    for (var i = 0; i < patched.length; i++) {
      if (ctx instanceof patched[i].C) {
        var p = patched[i];
        if (s.drawFb === null) {
          if (s.vp) { var a = s.vp, x0 = Math.round(a[0] * cst.sx), y0 = Math.round(a[1] * cst.sy); p.vp.call(ctx, x0, y0, Math.round((a[0] + a[2]) * cst.sx) - x0, Math.round((a[1] + a[3]) * cst.sy) - y0); }
          if (s.sc) { var b = s.sc, u0 = Math.round(b[0] * cst.sx), v0 = Math.round(b[1] * cst.sy); p.sc.call(ctx, u0, v0, Math.round((b[0] + b[2]) * cst.sx) - u0, Math.round((b[1] + b[3]) * cst.sy) - v0); }
        }
        return;
      }
    }
  }

  // resizing a canvas wipes it. doing that right after the page drew its frame
  // shows a blank canvas (the page background) until the next frame, a visible
  // flash. so scale changes only mark the canvases dirty; the pump applies them
  // right before it runs the page's frame, which redraws immediately
  var dirty = false, dirtySince = 0;
  function setScale(s) {
    s = Math.round(clamp(s) * 100) / 100;
    if (s === scale) return;
    scale = s;
    if (!dirty) { dirty = true; dirtySince = performance.now(); }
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
    if (n && n.postMessage) n.postMessage(JSON.stringify({ fps: Math.round(fps * 10) / 10, scale: scale, speed: Math.round(speed * 100) / 100 }));
  }

  raf(pump);

  window.__dbx = {
    configure: function (c) {
      for (var k in c) CFG[k] = c[k];
      if (!CFG.dynamic) setScale(CFG.manual);
      else if (scale > cap()) setScale(cap());
      holdUpUntil = 0; holdDownUntil = 0; probe = null;
    },
    get fps() { return fps; },
    get scale() { return scale; },
    get speed() { return speed; },
    get target() { return target(); }
  };
})();
