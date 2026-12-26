// Cache only public assets. The last public score lives in localStorage.
const CACHE = 'krikbuzz-shell-react-v1';
const files = ['/', '/index.css', '/app.js', '/icon.svg', '/ground.svg', '/manifest.webmanifest','/192.png','/512.png'];
self.addEventListener('install', e => e.waitUntil(
  caches.open(CACHE).then(c => c.addAll(files)).then(() => self.skipWaiting())
));
self.addEventListener('activate', e => e.waitUntil((async () => {
  for (const key of await caches.keys()) {
    if (key.startsWith('krikbuzz-shell-') && key !== CACHE) await caches.delete(key);
  }
  await self.clients.claim();
})()));
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== location.origin || !files.includes(u.pathname)) return;
  e.respondWith((async () => {
    const cache = await caches.open(CACHE);
    try {
      const response = await fetch(e.request);
      if (response.ok) await cache.put(u.pathname, response.clone());
      return response;
    } catch {
      return (await cache.match(u.pathname)) || Response.error();
    }
  })());
});
