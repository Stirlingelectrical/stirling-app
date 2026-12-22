/* Stirling App offline cache: opens instantly from the phone, updates in the background */
const C = 'stirling-v2';
const SHELL = './';
self.addEventListener('install', e => {
  self.skipWaiting();
  e.waitUntil(caches.open(C).then(c => c.add(new Request(SHELL, { cache: 'reload' })).catch(() => {})));
});
self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== C).map(k => caches.delete(k)))).then(() => self.clients.claim()));
});
function isShell(req, url) {
  if (req.mode === 'navigate') return true;
  return url.origin === location.origin && /\/stirling-app\/(index\.html)?$/.test(url.pathname);
}
self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  // the page itself
  if (isShell(req, url)) {
    const fresh = fetch(new Request(url.origin + url.pathname, { cache: 'no-store' })).then(r => {
      if (r && r.ok) { const cp = r.clone(); caches.open(C).then(c => c.put(SHELL, cp)); }
      return r;
    });
    if (req.cache === 'reload' || url.searchParams.has('v')) {
      e.respondWith(fresh.catch(() => caches.match(SHELL)));
      return;
    }
    // network first (3.5 s), saved copy if the signal is bad
    e.respondWith(new Promise(res => {
      let done = false;
      const t = setTimeout(() => { caches.match(SHELL).then(h => { if (h && !done) { done = true; res(h); } }); }, 3500);
      fresh.then(r => { if (!done) { done = true; clearTimeout(t); res(r); } })
        .catch(() => caches.match(SHELL).then(h => { if (!done) { done = true; clearTimeout(t); res(h || Response.error()); } }));
    }));
    return;
  }
  // never cache the version check
  if (url.pathname.endsWith('version.json')) return;
  // pictures, icons and libraries: keep a copy
  const lib = url.hostname === 'cdnjs.cloudflare.com';
  const img = url.origin === location.origin && /\.(png|jpg|svg|json)$/.test(url.pathname);
  if (lib || img) {
    e.respondWith(caches.open(C).then(c => c.match(req).then(hit => hit || fetch(req).then(r => {
      if (r && (r.ok || r.type === 'opaque')) c.put(req, r.clone());
      return r;
    }))));
  }
});
