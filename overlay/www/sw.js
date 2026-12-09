/* Minimal cache-first app-shell Service Worker for Tenda F6 Minimal OS.
 * Note: Browsers only activate Service Workers on secure contexts (https:// or localhost);
 * on plain LAN http://customwifi.com/ this file is safely skipped without error.
 * Created by Ruhul Amin Bokshi
 */
var CACHE_NAME = "tenda-f6-shell-v2";
var SHELL_ASSETS = [
  "/",
  "/index.html",
  "/login.html",
  "/style.css",
  "/crypto.js",
  "/app.js",
  "/manifest.json",
  "/icon.png",
  "/icon-512.png",
  "/favicon.ico"
];

self.addEventListener("install", function (ev) {
  ev.waitUntil(
    caches.open(CACHE_NAME).then(function (cache) {
      return cache.addAll(SHELL_ASSETS);
    }).then(function () {
      return self.skipWaiting();
    })
  );
});

self.addEventListener("activate", function (ev) {
  ev.waitUntil(
    caches.keys().then(function (keys) {
      return Promise.all(keys.map(function (k) {
        return k !== CACHE_NAME ? caches.delete(k) : Promise.resolve();
      }));
    }).then(function () {
      return self.clients.claim();
    })
  );
});

self.addEventListener("fetch", function (ev) {
  var req = ev.request;
  if (req.method !== "GET") return;
  var url = req.url || "";
  if (url.indexOf("/goform/") !== -1 || url.indexOf("/cgi-bin/") !== -1 || url.indexOf("/login/") !== -1) {
    return;
  }
  ev.respondWith(
    caches.match(req).then(function (cached) {
      return cached || fetch(req);
    })
  );
});
