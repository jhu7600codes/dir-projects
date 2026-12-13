// injected at document start (before any page script) into dynablocks.org frames.
// - measures fps with its own rAF loop
// - renders webgl canvases at a fraction of the size the page asks for, while
//   keeping css size (on-screen size) and every size the page can read unchanged,
//   so touch/pointer math in the page stays correct
// - scales gl.viewport/gl.scissor only while the default framebuffer is bound,
//   so render targets the page creates are untouched
(function () {
  'use strict';
  if (window.__dbx) return;

  var CFG = /*DBX_CFG*/{ dynamic: true, manual: 1, thermalCap: 1, report: true }/*END*/;

  var MIN = 0.5;          // hard floor: never below 50%
  var TARGET = 60;        // fps we want at minimum
  var LOW = 56.5;         // below this a window counts as "missing 60"
  var HIGH = 59;          // at/above this a window counts as "comfortably 60"

  var scale = clamp(CFG.dynamic ? cap() : CFG.manual);

  function cap() { return Math.max(MIN, Math.min(1, CFG.manual, CFG.thermalCap)); }
  function clamp(s) { return Math.max(MIN, Math.min(cap(), s)); }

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
    if (!c.style.width && Math.abs(parseFloat(cs.width) - st.lw) < 0.5) { c.style.width = st.lw + 'px'; st.ownW = true; }
    if (!c.style.height && Math.abs(parseFloat(cs.height) - st.lh) < 0.5) { c.style.height = st.lh + 'px'; st.ownH = true; }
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
    var st = { lw: realW(c), lh: realH(c), sx: 1, sy: 1, ok: false, ownW: false, ownH: false, ctx: ctx };
    managed.set(c, st);
    list.push(new WeakRef(c));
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
      applySize(this, st);
      resync(st);
    }
  });

  CP.getContext = function (type) {
    var ctx = getContext.apply(this, arguments);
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

  function setScale(s) {
    s = Math.round(clamp(s) * 100) / 100;
    if (s === scale) return;
    scale = s;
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

  // ------------------------------------------------------------ fps + control
  var raf = window.requestAnimationFrame.bind(window);
  var frames = 0, winStart = 0, fps = 0;
  var low = 0, high = 0;
  var probe = null;          // { fps, scale, t } right after a downscale step
  var holdDownUntil = 0;     // gpu isn't the bottleneck: don't trade quality for nothing
  var holdUpUntil = 0;       // last raise caused a drop: don't oscillate
  var lastRaise = 0;

  function control(now) {
    if (!CFG.dynamic) { setScale(CFG.manual); return; }
    if (scale > cap()) setScale(cap());

    // did the last downscale actually buy fps? if not we're cpu/js bound: undo it
    if (probe && now - probe.t > 1900) {
      if (fps < probe.fps + 1.5 && fps < LOW) { setScale(probe.scale); holdDownUntil = now + 20000; }
      probe = null;
    }

    low = fps < LOW ? low + 1 : 0;
    high = fps >= HIGH ? high + 1 : 0;

    if (low >= 2 && scale > MIN && now > holdDownUntil && !probe) {
      if (now - lastRaise < 4000) holdUpUntil = now + 30000;
      var step = fps < 40 ? 0.15 : fps < 50 ? 0.1 : 0.05;
      probe = { fps: fps, scale: scale, t: now };
      setScale(scale - step);
      low = 0;
    } else if (high >= 5 && scale < cap() && now > holdUpUntil) {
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
      if (!st.ok && scale !== 1) { applySize(c, st); resync(st); }
    }
    return any;
  }

  function tick(now) {
    if (!winStart) winStart = now;
    frames++;
    var dt = now - winStart;
    if (dt >= 1000) {
      fps = frames * 1000 / dt;
      frames = 0;
      winStart = now;
      if (anyCanvas()) control(now);
      report();
    }
    raf(tick);
  }

  document.addEventListener('visibilitychange', function () {
    // throttled background frames must not count as "slow"
    frames = 0; winStart = 0; low = 0; high = 0; probe = null;
  });

  function report() {
    if (!CFG.report || window.top !== window) return;
    var n = window.dbxNative;
    if (n && n.postMessage) n.postMessage(JSON.stringify({ fps: Math.round(fps * 10) / 10, scale: scale }));
  }

  raf(tick);

  window.__dbx = {
    configure: function (c) {
      for (var k in c) CFG[k] = c[k];
      if (!CFG.dynamic) setScale(CFG.manual);
      else if (scale > cap()) setScale(cap());
      holdUpUntil = 0; holdDownUntil = 0; probe = null;
    },
    get fps() { return fps; },
    get scale() { return scale; },
    target: TARGET
  };
})();
