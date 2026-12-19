# LINE-Windows-Android-App — port status

All protocol work is verified live in `recon/` (Python). `core/LineProtocol.kt`
is the Kotlin port of everything verified so far.

## Verified end-to-end (Python, recon/)
- QR+PIN login -> cert + accessTokenV3 JWT + refreshToken + mid + E2EE key
- getProfile / getContacts / getMessageBoxes / getPreviousMessagesV2WithRequest
- E2EE v2 text send (AES-256-GCM) — real message delivered to a friend
- E2EE v2/v1 decrypt of real received messages
- E2EE self key from QR metaData.encryptedKeyChain

## Reuse from Android_App (old project), same package `com.taka4602.line_chrome.line`
- `Thrift.kt` — TBinary+TCompact pack/unpack, fields{} builder  [use as-is]
- `Crypto.kt` — x25519KeyPair/x25519Shared, aesGcm*, aesCbc*, sha256, xorHalf,
  i32be, pkcs7, randomBytes  [use as-is]
- `LineTypes.kt`, `E2eeStore.kt`, `SessionStore.kt` — mostly reusable
- `Legy.kt`, ObsParams, XxHash32 — DEAD (legy AES proxy not used anymore)

## To wire into the app
1. Copy Thrift.kt + Crypto.kt + LineProtocol.kt into the new app's line package.
2. Login UI: show QrLoginStart.qrUrl as QR image; then qrLoginWaitScan ->
   qrLoginVerify (returns PIN to show if not null) -> qrLoginFinish.
   Persist accessToken/certificate/mid/refreshToken + self keys.
3. Chats list = getMessageBoxes; history = getPreviousMessages;
   names = getContacts.
4. Polling: settled — `sync` on /P4 (probed: fetchOps/fetchOperations rejected,
   /P3 returns zero-byte bodies, /SYNC5 rejects TCompact). sync answers
   instantly, so the poll loop short-polls at the ShortPoll interval.
   See POLLING.md.
5. Media: message chunks only cover text; OID media fetch + sticker (ctype 7)
   still need implementation (obs endpoints — reuse old OBS code path if
   reachable with new headers; unverified).
6. Token refresh: AccessTokenRefreshService (see CHRLINE services/thrift) —
   exchange refreshToken JWT for new accessToken before ~7d expiry.
7. Group E2EE: separate path (E2EEGroupSharedKey) — CHRLINE e2ee.py
   tryRegisterE2EEGroupKey / getE2EELocalPublicKey for reference.

## Key facts (details in recon/FINDINGS.md)
- Host: legy-jp.line-apps.com (legy.line-apps.com works too), plain thrift POST
- X-Line-Application: DESKTOPWIN\t26.6.0.4004\tWINDOWS\t10.0.26200-11NT
- User-Agent: DESKTOP:WINDOWS:10.0.26200-11NT(26.6.0.4004)
- X-LAP: 5, X-LPV: 1, x-lal: ja_JP, X-Line-Access: <JWT>
- TCompact on /S4 /acct/*; TBinary on auth: /api/v3p/rs, /api/v3/TalkService.do
  (/api/v4p/rs is Android-only — DESKTOPWIN gets 200 + empty body)
- getMessageBoxes/getPreviousMessagesV2WithRequest: request struct in field 2
- Plain-text sendMessage is rejected (err 82) — always E2EE v2 chunks
