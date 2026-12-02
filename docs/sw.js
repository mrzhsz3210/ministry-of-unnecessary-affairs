// Refresh the version with python tools/web_cache.py after changing the web app.
const BUILD = "1eb12a07edb0dfe3";
const scope = new URL(self.registration.scope);
const prefix = "ministry-offline:" + scope.pathname + ":";
const cacheName = prefix + BUILD;
const files = [
  "index.html", "style.css", "app.js", "engine.js", "catalog.js", "store.js", "pwa.js",
  "manifest.webmanifest", "assets/office_desk.webp", "assets/apple-touch-icon.png",
  "assets/icon-192.png", "assets/icon-512.png"
];
const paths = new Map(files.map(name => [new URL(name, scope).pathname, new URL(name, scope).href]));

self.addEventListener("install", event => {
  // Activate only a complete edition; keep existing tabs on their original bundle.
  event.waitUntil(caches.open(cacheName).then(cache =>
    cache.addAll([...paths.values()].map(url => new Request(url, { cache: "reload" })))
  ));
});

self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(key => key.startsWith(prefix) && key !== cacheName).map(key => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== scope.origin) return;
  const entry = url.pathname === scope.pathname || url.pathname === scope.pathname.slice(0, -1);
  const asset = entry ? new URL("index.html", scope).href : paths.get(url.pathname);
  if (!asset) return;
  event.respondWith((async () => {
    const cache = await caches.open(cacheName);
    return (await cache.match(asset)) || fetch(request);
  })());
});
