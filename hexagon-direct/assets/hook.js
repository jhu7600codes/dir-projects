// forms: android can't see what a page posts, so the page hands it to the app, which sends it around the vpn
(function () {
  if (window.__hx) return; var n = 0, wait = window.__hx = {}, real = window.fetch;
  function b64(buf) { var u = new Uint8Array(buf), s = ''; for (var i = 0; i < u.length; i += 8192) s += String.fromCharCode.apply(null, u.subarray(i, i + 8192)); return btoa(s); }
  function bytes(s) { s = atob(s); var u = new Uint8Array(s.length); for (var i = 0; i < u.length; i++) u[i] = s.charCodeAt(i); return u; }
  window.__hxDone = function (id, code, head, body, err) {
    var w = wait[id]; delete wait[id]; if (!w) return; if (err) return w[1](new TypeError(err));
    w[0](new Response(code === 204 || code === 304 ? null : bytes(body), { status: code, headers: head }));
  };
  function send(req) {
    return req.arrayBuffer().then(function (buf) {
      return new Promise(function (ok, no) {
        var id = ++n, h = {}; wait[id] = [ok, no]; req.headers.forEach(function (v, k) { h[k] = v; });
        HexDirect.send(id, req.method, req.url, JSON.stringify(h), b64(buf));
      });
    });
  }
  window.fetch = function (a, b) {
    var r = new Request(a, b);
    if (r.method === 'GET' || r.method === 'HEAD' || new URL(r.url).origin !== location.origin) return real.apply(this, arguments);
    return send(r);
  };
  // works even when the site's own scripts didn't load
  window.addEventListener('submit', function (e) {
    var f = e.target; if (e.defaultPrevented || (f.method || '').toLowerCase() !== 'post') return; e.preventDefault();
    var d = new FormData(f, e.submitter || undefined), u = new URLSearchParams(); d.forEach(function (v, k) { if (typeof v === 'string') u.append(k, v); });
    var to = (e.submitter && e.submitter.getAttribute('formaction')) || f.getAttribute('action') || '';
    var url = new URL(to, location.href); if (url.origin !== location.origin) return;
    send(new Request(url, { method: 'POST', body: u, headers: { accept: 'text/html' } })).then(function (r) {
      var go = r.headers.get('x-hx-location'); if (go) { location.href = go; return; }
      return r.text().then(function (t) { document.open(); document.write(t); document.close(); });
    }).catch(function (x) { alert('that did not go through: ' + x.message); });
  });
})();
