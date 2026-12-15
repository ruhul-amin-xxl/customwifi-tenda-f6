# Changelog

## v1.2.0 — 2026-12-16
- **Light dashboard redesign (visible overhaul, original design):** clean white dashboard with red accent — white sidebar navigation with light-pink active item and red edge bar, white rounded stat/status cards with soft shadows, big dark page headings, red pill buttons and switches, light inputs, a red internet-usage line graph across the hero card, pulsing online dot, animated card/nav/button transitions, white login card, and a floating white bottom dock on mobile. No third-party branding.
- Visible `v1.2.0` version badge in the sidebar, mobile topbar, and login page, plus cache-busted asset URLs (`?v=120`) and a new service-worker cache name so browsers cannot keep serving the old UI after flashing.
- All v1.1.0 fixes kept: LAN/DHCP/DNS save endpoint with fallback, honest HTTP/empty-response errors, no silent LAN defaults.
- Firmware: `out/tenda-f6-minimal-os-v1.2.0.bin` (765,952 B, SHA-256 c49df5992ad4868f7a42bb579e8e6f25774e41b87194a2498764abbc05c4cc40); TFTP image `out/tenda-f6-minimal-os-v1.2.0-tftp-cs6c.bin` (764,946 B, SHA-256 3751a2a9a3a08f53c61e3e38a2c5bdcea3b59700aa216248af7d89bf212c6ec9).

## v1.1.0 — 2026-12-16
- Fixed LAN/DHCP/DNS save: `saveLan()` now posts `lanCfg` to `goform/setSysTools` first (matching the read endpoint) with automatic `goform/setNAT` fallback on an empty/unconfirmed reply, so public DNS such as AdGuard `94.140.14.14` / `94.140.15.15` can be set.
- Honest errors: HTTP status is surfaced, 401/403 routes to the login screen, and an empty `errCode` is reported as "not confirmed" instead of the old `Operation failed (code ).`
- No silent LAN defaults: if LAN settings cannot load, saving is disabled instead of guessing an IP/pool; DHCP pool fields are only sent when DHCP is on.
- First animated glass/neon responsive UI pass with reduced-motion support (superseded by the v1.2.0 light dashboard redesign the same day).
- LAN-save regression tests (both endpoints, unknown-module empty errCode, HTTP 403, UI guards); mock server updated to reproduce those cases.
- Firmware: `out/tenda-f6-minimal-os-v1.1.0.bin` (765,952 B, SHA-256 29b238376e71172a48ff4dd87c261e579510fb17c3e37980e890924a4ef0947e).
