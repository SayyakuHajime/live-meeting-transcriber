# Backend protocol (version 1)

Everything a client (the desktop overlay, the web page, and the planned Android and iOS apps) can send to or receive from the backend. This document was written from `src/lmt/server.py`, `pipeline.py`, `transcript.py` and `ambient.py`; `tests/test_ambient.py` checks the ambient stream's rules. If the code and this page disagree, the code is right: please fix the page.

- Transport: one WebSocket at `/ws` (JSON text frames, UTF-8) plus a few HTTP endpoints. Default `http://127.0.0.1:8700`.
- By default the server listens on localhost only and needs no login there. With `--lan` it also serves paired phones: see **Authentication** below.
- **Host and Origin are checked** (`src/lmt/security.py`). `Host` must be `127.0.0.1`, `localhost` or `[::1]` (more names via `LMT_ALLOWED_HOSTS`; `--dev-emulator` / `LMT_DEV_EMULATOR=1` adds `10.0.2.2` for the Android emulator in development), otherwise `403`. A request with an `Origin` header (every browser WebSocket and cross-site POST) must come from this same server, otherwise `403`. This stops a web page you have open from reading the live transcript, starting the microphone or, through DNS rebinding, reading saved sessions. Clients that send no `Origin` (the overlay, curl, a phone app) are not affected.
- WebSocket frames from clients are limited to 64 KiB. Saved transcripts are created `0600` in `0700` folders.
- The `state` message carries `protocol`. Clients should refuse a higher major version than they know and ignore message types and fields they do not recognise (the server adds new ones without bumping the version).

## Authentication (phones, `--lan`)

Clients on this computer (the overlay, the web page, curl) need nothing. Every other client needs a device token.
**Transport is HTTPS/WSS with a self-signed certificate that the phone pins** (see "TLS and pinning" below). `--no-tls` serves plain HTTP instead and is **unsafe**: on shared Wi-Fi anyone can read the captions, tokens and pairing codes. mDNS discovery is not built yet.

- `lmt --lan` binds the Tailscale address (100.64.0.0/10) if the machine has one, otherwise every interface; `--bind ADDR` picks the address. Without Tailscale (for example `tailscaled` is down) it prints a note and serves on the local network addresses instead. The default stays `127.0.0.1`.
- **Two listeners, one port.** Phones use `https://<address>:PORT` and `wss://…/ws` on the LAN/Tailscale address(es). Loopback stays plain HTTP on `127.0.0.1:PORT`, unchanged for the overlay, the web settings page and curl. (With a wildcard bind, TLS mode listens on each concrete address, so loopback can keep the port.)
- `Host` must be loopback or one of the server's own addresses/hostname (only with `--lan`). `Origin` rules are unchanged.
- A request is "local" when the TCP peer is loopback and it carries no `X-Forwarded-For`/`Forwarded`/`X-Real-IP` header (a reverse proxy would otherwise make everything look local). Anything else needs `Authorization: Bearer <token>` on every request, including the `/ws` handshake. Tokens in a query string are not accepted. Missing or wrong token: `401` with `WWW-Authenticate: Bearer`. The only exception is `POST /api/pair`.
- Pairing: the desktop shows a code (Settings, "Pair phone", or `lmt pair`). 8 characters from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789` (40 bits), shown `XXXX-XXXX`, single use, valid 120 s, burned after 5 wrong tries, one active code at a time. `POST /api/pair` is limited to 10 requests per minute per peer (`429`).
- **TLS and pinning.** On the first `--lan` run the server creates a self-signed ECDSA P-256 certificate in the data dir (`cert.pem`, `key.pem` mode `0600`, folder `0700`), valid 825 days, with every local interface IP (Tailscale included), the hostname and `localhost` as SANs. There is no CA, so phones must not rely on normal chain validation: they **pin the fingerprint**, the lowercase hex SHA-256 of the DER certificate (64 characters), and compare it to the one presented in the handshake (hostname/IP checks are then redundant, and a changed DHCP address does not break the pin).
  - **QR pairing:** the `lmt://pair?...&fp=<fingerprint>` URI carries the fingerprint, so the phone pins it before sending the code. The QR is read from the computer's screen, which is the trust anchor.
  - **Manual entry:** the phone connects, shows the fingerprint it received grouped in 4-character blocks, and the user confirms it against the one on the computer (`lmt pair` or Settings > Pair phone). Only then does the phone send the code. The phone stores the confirmed fingerprint with the token and refuses any other certificate afterwards.
  - **Rotation:** the certificate is regenerated automatically (and logged) when it is within 30 days of expiry or when the computer gains an address or hostname the SAN lacks. The fingerprint then changes: a phone that sees a different fingerprint must fail closed and ask the user to **pair again**. Tokens survive, but the pin has to be re-established, so re-pair from a QR.
  - `GET /api/ping` also returns the fingerprint, so a client can check what it pinned.
- Tokens are 256-bit random strings. The server keeps only their SHA-256 in `devices.json` (mode `0600`, in the data dir) with the device name and timestamps.

| Endpoint | Who | Body / result |
|---|---|---|
| `POST /api/pair/new` | loopback only | `{"code": "ABCD-EFGH", "expires_in": 120, "server_id": "…", "name": "<hostname>", "urls": ["https://100.x.y.z:8700"], "fingerprint": "<64 hex>", "tls": true, "uri": "lmt://pair?host=<ip%3Aport>&code=ABCDEFGH&id=<server_id>&fp=<64 hex>", "lan": true, "warning": null}`. `urls` is empty and `lan` false without `--lan`; with `--no-tls` the URLs are `http://`, `fingerprint` is `""`, `tls` false and `fp` is omitted from the URI |
| `POST /api/pair` | anyone, no token | in `{"code": "ABCD-EFGH", "device": "Pixel 9"}` (case, spaces and the dash are ignored); out `{"token": "…", "server_id": "…", "name": "…"}`. Wrong, expired, reused or burned code: `403 {"error": "invalid or expired code"}` |
| `GET /api/ping` | token (or loopback) | `{"ok": true, "server_id": "…", "name": "…", "protocol": 1, "fingerprint": "<64 hex or empty>"}`. Cheap check that host and token are valid |
| `GET /api/devices` | loopback only | `{"devices": [{"id", "name", "created", "last_seen"}]}` (Unix seconds) |
| `DELETE /api/devices/<id>` | loopback only | revokes the token and closes that device's open sockets (close code `4001`) |
| `GET /api/pair/qr.svg[?code=]` | loopback only | SVG QR of the active code's `uri`; `404` when there is no active code or `code` differs |

Management endpoints refuse remote clients even with a valid token, so a stolen phone cannot pair more devices or list them.

## Connecting

On connect the server sends one `state` message with everything needed to draw the screen, then streams events. Reconnect with a fresh `state`; the transcript is inside it, so there is no replay.

## Server to client messages

All have `"type"`. Times in `start`/`end` are seconds since the recording started.

### `state` (on connect, and when the engine state changes)

```json
{"type": "state", "protocol": 1,
 "engine": {"status": "ready", "error": "", "detail": "", "model": "multi", "language": "mix",
            "models": {"en": {"label": "...", "languages": ["en-US"]}}},
 "devices": {"mics": [{"name": "...", "description": "..."}], "monitors": [...],
             "default_mic": "...", "default_monitor": "..."},
 "demo": false, "gpu": {"name": "RTX 3050 Laptop GPU", "used_mib": 1480, "total_mib": 4096},
 "recording": false, "session": null}
```

- `engine.status`: `stopped`, `starting`, `ready` or `error`. In `mix` language `ready` means Whisper is loaded.
- `engine.language`: `en-US`, `ja-JP`, `auto` or `mix` (Indonesian + Japanese + English).
- `gpu` is `null` without an NVIDIA GPU.
- `session` is `null` before the first recording, else the snapshot below.

### `recording`

`{"type": "recording", "recording": true|false, "session": <snapshot>|null}`. Sent on start and on stop; on stop it carries the final snapshot.

### `partial`

`{"type": "partial", "channel": "sys"|"mic", "text": "..."}`. The words still being spoken on a channel. Replace, do not append; `text: ""` clears it. Mixed mode sends these about every 1.5 to 4 s, the Nemotron modes much faster.

### `final`

```json
{"type": "final",
 "segments": [{"id": 12, "channel": "sys", "speaker": "sys:1", "text": "電子処方箋トラブルで使えない",
               "start": 27.3, "end": 31.1, "romaji": "denshi shohou sen toraburu de tsukaenai",
               "ruby": [["電子", "でんし"], ["処方箋", "しょほうせん"]], "lang": "ja"}],
 "speakers": [{"key": "sys:1", "name": "Speaker 1", "words": 120, "share": 0.6}]}
```

A sentence that will not change. `speaker` is a stable key: `you` (the microphone), `others` (system audio without speaker separation, always the case in `mix`), or `sys:N`. `lang` is `id`, `ja`, `en`, or `""` when unknown (the Nemotron modes). `romaji` is set for Japanese text only. `ruby` is a list of `[surface, furigana]` pieces and is `[]` unless the text contains kanji. Join segments of one speaker into a paragraph when `start - previous.end <= 2.0` s.

### `speakers`, `title`

`{"type": "speakers", "speakers": [...]}` after a rename, `{"type": "title", "title": "..."}` after a title change.

### `levels` (about 5 per second while recording)

`{"type": "levels", "mic": 0.12, "sys": 0.40, "lag": 1.1, "elapsed": 63.2}`. Loudness 0..1 per channel, caption latency in seconds, seconds since start. Not for ambient surfaces (see `ambient`).

### `ambient` (throttled, for system surfaces)

```json
{"type": "ambient", "protocol": 1, "seq": 7, "recording": true, "started_at": 1764780123.4, "lag": 1.1,
 "last": {"speaker": "sys:1", "name": "Speaker 1", "text": "...", "lang": "id"}}
```

Meant for Android promoted notifications and widgets, iOS Live Activities and the Dynamic Island, which refresh on a budget. Rules (see `src/lmt/ambient.py`):

- Sent immediately when recording starts or stops.
- A new finished sentence is sent at most every 2 s; the newest one wins.
- Otherwise only a heartbeat every 3 s, and only if the latency moved by about 0.5 s or more.
- The payload stays under 1 KB (measured 105 to 260 bytes). `last.text` keeps the **end** of a long sentence and is cut at 240 characters.
- There is no elapsed counter: run your own timer from `started_at` (unix seconds). `last` is absent until the first sentence of a recording.
- In a 60 s mixed-mode test: 16 ambient messages against 299 `levels`, 35 `partial` and 15 `final`.

### `gpu`, `warn`, `error`

`{"type": "gpu", "gpu": {...}|null}` when VRAM use changes (small, the transcript is not resent). `{"type": "warn"|"error", "message": "..."}`: shown to the user; a `warn` is sent once per distinct problem.

### Session snapshot

`{"session_id": "2026-12-03_200449", "title": "...", "segments": [<segment>...], "names": {"sys:1": "Speaker 1"}, "speakers": [...]}`.

## Client to server messages

| `type` | Fields | Effect |
|---|---|---|
| `start` | `mic`, `sys` (names from `devices`, or empty), `language` (`en-US`, `ja-JP`, `auto`, `mix`), `title` | Start recording (`language` as in `engine.language`; `mix` needs Whisper, others need the engine) |
| `stop` | | Stop and flush |
| `rename` | `key`, `name` | Rename a speaker (empty name resets it) |
| `title` | `title` | Set the session title |
| `engine` | `model` (`en` or `multi`) | Restart the Nemotron engine; ignored while recording |
| `devices` | | Re-list audio devices (answered with a new `state`) |

Errors are reported as an `error` message, not by closing the socket. Invalid input is refused the same way: a frame that is not a JSON object, an unknown `language`, a `mic`/`sys` that is not a listed device, or `title`/`name`/`key` text that is not a string of at most 200 (`key`: 40) characters. A frame over 64 KiB closes the socket (1009).

## HTTP

| Method and path | Purpose |
|---|---|
| `POST /api/start`, `POST /api/stop`, `POST /api/toggle` | Control without a socket (what the overlay and a hotkey use). Start uses the default microphone and the default speaker monitor |
| `GET /api/status` | `{"recording", "engine", "error", "whisper": {final_ms, finals, partial_ms, partials, audio_s}}`; `409` with `error` when a start fails |
| `GET /api/export?fmt=md\|txt\|srt\|json` | The current session as a download |
| `GET /api/sessions?limit=50` | Saved sessions, newest first: `{"sessions": [{"id", "title", "started_at" (unix, from the local-time folder name), "duration" (s), "segments", "words", "speakers", "languages", "live"}]}`. `live: true` is the session being recorded now |
| `GET /api/sessions/<id>` | One session as the snapshot above (same shape as `session` in `state`). `id` must look like `2026-12-03_200449`; anything else is a 404 |
| `GET /api/sessions/<id>/export?fmt=...` | Download a saved session |
| `GET /` and `/static/...` | The web page |

Sessions are also written as they happen to `~/.local/share/live-meeting-transcriber/sessions/<id>/transcript.jsonl` (one segment per line) with `meta.json` for title and names. Older sessions may lack newer segment fields (`lang`, `ruby`); the server fills in defaults, and a half-written last line from a crash is skipped.
