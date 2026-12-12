// Service worker de Doña Burger.
// Guarda la "cáscara" de la app (HTML, CSS, JS, íconos) para que abra rápido y sin red.
// Las llamadas a la API NO pasan por aquí: los pedidos siempre son en vivo.
const VERSION = 'donaburger-v3';
const CASCARA = [
  './',
  './login.html',
  './mostrador.html',
  './cocina.html',
  './admin.html',
  './scripts.js',
  './styles/styles.css',
  './manifest.json',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './icons/icon-maskable-512.png',
  './icons/apple-touch-icon.png'
];

self.addEventListener('install', event => {
  event.waitUntil(caches.open(VERSION).then(cache => cache.addAll(CASCARA)));
  self.skipWaiting();
});

self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys()
      .then(claves => Promise.all(claves.filter(c => c !== VERSION).map(c => caches.delete(c))))
      .then(() => self.clients.claim())
  );
});

// Red primero: si hay conexión se sirve lo último (y se actualiza la copia);
// si no hay, se usa la copia guardada.
self.addEventListener('fetch', event => {
  const { request } = event;
  const url = new URL(request.url);
  if (request.method !== 'GET' || url.origin !== self.location.origin || url.pathname.startsWith('/api/')) return;

  event.respondWith(
    fetch(request)
      .then(respuesta => {
        if (respuesta.ok) {
          const copia = respuesta.clone();
          caches.open(VERSION).then(cache => cache.put(request, copia));
        }
        return respuesta;
      })
      .catch(() => caches.match(request, { ignoreSearch: true })
        .then(guardada => guardada || caches.match('./login.html')))
  );
});
