# Message delivery

How this client finds out that a message arrived, why it is built the way it
is, and which knobs change what. Adapted from the original project's
`POLLING.md` with what was verified live against this account's server.

The short version: LINE offers no push channel a third-party client can use,
so everything here is polling in one form or another — and the whole design is
shaped by one constraint: LINE restricts accounts that poll hard. Every
cadence below is a compromise between "messages arrive quickly" and "this
account still exists tomorrow".

## Why there is no push

Push for LINE mobile goes to LINE's own app through its own FCM registration.
There is no API that hands a third-party client a push channel and no way to
register for one. This client impersonates a **DESKTOPWIN secondary device** —
and desktop LINE does poll, which is what this mirrors. So the client asks,
repeatedly, forever, and that is why there is a permanent low-priority
"Connection" notification: Android will not keep the process alive in the
background without a foreground service.

## The measured reality on this account

Probed live (`recon/`, app fully stopped so nothing else holds the session):

- `sync` answers **in ~0.4s on every endpoint** (`/P4`, `/SYNC4`, `/S4`),
  whether there are 75 ops waiting or none — it does **not** hold the request.
- `fetchOps` / `fetchOperations` are rejected with `Invalid method name` on
  every endpoint that answers at all; `/P3` answers anything with a zero-byte
  body (a trap — see below).
- `sync`'s reply is not a bare op list: field 1 is the operations, field 3 is
  a **per-op-type sync map** (`{opType: {start, end, stride 360}}`). It is a
  chunked-synchronisation protocol, not a held connection — LINE has moved
  desktop clients to "sync on a timer", which is exactly what this client does.

So the honest description: this account has **no true long-poll**. The
"long-poll" machinery exists and is kept, but in practice every round is an
instant empty reply, the detector classifies it, and the effective delivery
path is a ~5s short-poll.

## The three paths

| Path | Runs | Driven by | Costs |
|---|---|---|---|
| **Poll** (`liveSession`) | continuously | `pollLoop` | 1 request per interval |
| **Fallback** | only after the poll throws | `fallbackSession` | 1 request per tick + sweep |
| **Safety net** | always, own coroutine | `syncLoop` | 1 cheap request per idle tick |

- The **fallback** is *reactive* — it exists because the poll failed.
- The **safety net** is *unconditional* — it runs even when the poll looks
  healthy, because "poll is silently broken" and "nothing to say" look
  identical from the outside.

A fourth loop, `watchOpenChat`, refreshes only the conversation on screen
(default 3s). Not a delivery path — it makes the open chat fresher.

## Route probing

`probePollRoute` tries `POLL_CANDIDATES` in order and keeps whichever answers
with a real payload (`strict` — a zero-byte body is a rejection, because that
is exactly how `/P3` once won the probe and delivered nothing for a whole
session while reporting itself Live):

| Endpoint | Method | On a live DESKTOPWIN account |
|---|---|---|
| `/P4`, `/SYNC4`, `/S4` | `sync` | **work** — `/P4` wins |
| `/P3` | anything | 200 + zero-byte body — rejected by `strict` |
| `/P4`,`/P5` | `fetchOps`/`fetchOperations` | `Invalid method name` |

`sync` takes its args **wrapped in a request struct at field 1** — sent flat
it answers `request is null`. Rejections accumulate in `pollDiagnostics` and
are surfaced under **Settings → Connection**.

`seedRevision()` runs first: every round means "ops after revision X".
Allowed to throw — a default of 0 asks for every op the account has ever seen.

## Short-poll detection

A genuine long-poll also returns instantly when a backlog is waiting, so a
fast reply alone proves nothing. `liveSession` requires repetition:

- each round is timed; `elapsed < INSTANT_MS` (1s) **and** `ops.isEmpty()`
  increments a counter;
- any non-empty batch, or any round that actually blocked, resets it;
- 3 consecutive instant-empties (`SHORT_POLL_AFTER`) switch to short-poll
  pacing — `Connection.Live(route, shortPolling = true)`.

In practice this fires immediately on this account (every round is instant)
and the effective rate is the **Short-poll interval**, not the long-poll
floor. The floor (2s) still exists as the guard for the first few rounds.

## The safety net

`syncLoop` — one cheap `getLastOpRevision()` per tick (25s default), skipped
entirely if an op landed within the quiet period (60s). Only when the server
revision moved does it pay for the expensive `buildSummaries()` sweep (one
`getRecentMessages` **per chat**, 8 at a time). That two-tier structure is the
whole trick: a per-chat sweep every 25s is exactly the request volume that
gets accounts banned; one revision check is affordable forever.

It also stamps `_lastCheck` → "Last background check" in **Settings →
Connection**, the quickest way to tell delivery is alive.

## The error banner

When the poll throws and the fallback takes over, the red banner appears —
"Live updates unavailable — checking periodically instead". It now tracks the
**last attempt**, not the session:

- a **successful** fallback check lowers the banner immediately (delivery
  works, even if the poll is still broken) — connection reads "Connected,
  checking every few seconds";
- a **failed** check re-arms it with the new error;
- full recovery (a re-probed poll session) clears it as before.

So red = "the last thing tried failed", not "something failed a while ago".

## The cadences

All in **Settings → Polling**, stored in `data/PollingSettings.kt`, read once
per tick so edits apply without a service restart:

| Setting | Default | Range | 0 means | Effective role on this account |
|---|---|---|---|---|
| Long-poll floor | 2s | 1–60s | **off** | guard only — the route never holds, so this barely fires |
| **Short-poll interval** | **5s** | 2–300s | **off** | **the actual delivery rate** |
| Fallback check | 10s | 5–600s | **off** | TalkService refresh when the poll throws |
| Fallback session | 10 min | 1–60 min | one check | how long to stay before re-probing |
| Safety-net check | 25s | 10–600s | **off** | revision compare while idle |
| Safety-net quiet | 60s | 10s–60min | never skip | skip window after a delivered op |
| On-screen refresh | 3s | 1–120s | **off** | extra freshness for the open chat |
| Background slowdown | 30s | 10–600s | **off** | floor under the request-firing loops while the screen is off or the app is unseen |

Background slowdown is a floor, not a cadence: while `uiVisible` is false
(MainActivity stopped) or `PowerManager.isInteractive` is false, the three
loops in `backgroundPaced` (short-poll, fallback check, safety-net) cannot
tick faster than it. Waits — FallbackSession, SafetyNetQuiet, LongPollFloor —
are untouched: stretching a wait buys nothing. Setting it to 0 restores the
old behaviour exactly.

The three `deliveryPaths` (floor, fallback, safety-net) all at 0 → the
service stops entirely; nothing arrives until one is re-enabled.

Fixed, deliberately not settable: `INSTANT_MS` (1s), `SHORT_POLL_AFTER` (3) —
a diagnosis threshold, not a cadence — and `PROBE_BACKOFF_MS` (30s) so a
failing probe cannot spin at network speed.

## Dead ends already probed — do not retry cheaply

- `fetchOps`/`fetchOperations` on `/P3`,`/P4`,`/P5` — `Invalid method name`
  or empty bodies, this account.
- `/SYNC5` — rejects TCompact framing (`0x92` protocol error), needs the newer
  framing if it is worth anything at all.
- A *held* connection — verified absent: with the app stopped and the session
  uncontended, every `sync` round still answers in ~0.4s.
- Timeline/MyHome (`/mh/api/*`) — rejects secondary-device tokens entirely
  (every header/token variant, code 500). This is why cover images do not
  work, unrelated to polling but found the same way.

## Foreground service type

`specialUse`, because `dataSync` is budgeted at six hours a day on Android
14+ and a messaging connection cannot be part-time. `onTimeout` is implemented
anyway (Android 15+): if the platform times the service out, it stops cleanly
with "Background time limit reached — reopen the app" rather than being killed
mid-flight.

## Diagnosing

**Settings → Connection** first: route, long/short-poll mode, last safety-net
check, probe output behind Copy when degraded. Then `adb logcat` —
note that on some devices (Xiaomi included) `Log.d` from third-party apps
never reaches the main buffer, so silent code paths are not proof of absence.

Healthy session:

```
LineClient     poll route resolved: /P4 sync (0 ops)
LineClient     starting from revision 19075
PollingService /P4 sync answers immediately; short-polling
```

## Source map

| File | What lives there |
|---|---|
| `service/PollingService.kt` | `pollLoop`, `liveSession`, `fallbackSession`, `syncLoop`, fixed constants |
| `data/PollingSettings.kt` | `PollingInterval` (labels, defaults, bounds, zero semantics) |
| `data/LineRepository.kt` | `refreshViaTalkService`, `applyOps`, `watchOpenChat`, `lastOpAt` |
| `line/LineClient.kt` | `fetchOps`, `probePollRoute`, `POLL_CANDIDATES`, `seedRevision` |
| `service/Notifier.kt` | per-chat notifications and announced-id dedupe |
| `ui/screens/SettingsScreen.kt` | Polling section, Connection detail |
