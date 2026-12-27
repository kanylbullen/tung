# Optional end-to-end encryption: implementation plan

Status: planned, nothing built. Written 2026-12-27 to be built in six pull
requests. Delete this file when the last one is merged; the lasting rules then
live in `docs/manual/` and `docs/decisions.md`.

Read `AGENTS.md` and `docs/manual/` (`sync.md`, `server.md`, `web.md`,
`watches.md`, `traps.md`) before starting a stage. Every stage needs a
security review with the strongest model.

## Goal

A user can opt in to encrypting their training data so that tung-server stores
only unreadable rows. Off by default. Accounts that turn it on lose MCP, the
REST API for training data and the server export.

## Threat model

| Threat | Protected? |
| --- | --- |
| Leaked database or backup | Yes, for data written after turning it on |
| Server operator reads the database | Yes |
| Server operator serves modified JavaScript to the web app | No |
| Server changes or forges rows | Yes, clients reject them |
| Server deletes, withholds or replays old rows | No |
| Someone has an unlocked device | No, the local log is unchanged |

The server still sees the email address, table, row id, timestamps, row count
and size, so roughly when and how much someone trains.

**The landing page's visit counting is a risk for the web app.** The landing
page and the web app share an origin, so a script loaded on the landing page
(`TUNG_ANALYTICS_SCRIPT_URL`, off by default) can read what the app stores in
the browser. That already covers the local log and the session token. With
encryption it could also use the stored key, even a non-exportable one.
Proposal: the web app gets its own origin before encryption ships on the web
(stage 4).

## Keys

- One random 128-bit **recovery key** per account, generated on a device and
  never sent to the server. It is not derived from the password: the server
  receives the password at sign-in, and Google and Apple accounts have none.
- Shown as 26 characters plus a check character. The user confirms it is saved
  before anything is encrypted.
- The encryption key is derived from it with HKDF-SHA256. Each row is
  encrypted with AES-256-GCM and a new random 96-bit nonce.
- The server stores a `key_id` and an encrypted check value, so a new device
  can tell that the entered key is right.
- Storage: Android Keystore, Apple Keychain (this device only), and in the
  browser a non-exportable key in IndexedDB. Signing out forgets the key, and
  so does a device whose token the server rejects (401).

### Getting the key to a new device

| Device | How |
| --- | --- |
| Phone or browser | The user types or pastes the recovery key |
| Wear OS in companion mode | Not needed: it talks to the phone, not the server |
| Wear OS standalone | A Data Layer **message** from the paired phone (not a DataItem, which persists) |
| Apple Watch | WatchConnectivity from the iPhone (does not exist yet, must be built) |
| Wear OS without a paired phone | Not supported with encryption in the first version |

A lost key means the server's data cannot be recovered. A device that still has
the log can turn encryption off, or start over with a new key.

A lost device: "Sign out other devices" stops it syncing, but what it already
has stays on it. If the key may have leaked, turn encryption off and on again,
which makes a new key.

## Wire format and sync

Encryption is a wrapper around core's `SyncTransport`
(`core/.../core/sync/SyncLoop.kt`). `SyncLoop`, Room and the web's IndexedDB
do not change.

- Each row class in `SyncProtocol.kt` gets an optional `enc` field. An
  encrypted row sends only `id`, `updated_at`, `deleted_at` and `enc`; the
  other fields are already optional on the wire.
- `enc` holds a format version, the nonce and the ciphertext of the row's
  JSON. The additional authenticated data binds it to the user id, table, id,
  `updated_at` and `deleted_at`.
- Tombstones are encrypted too (an empty payload), so the server cannot make
  up deletions.
- The request carries the `key_id`. For an encrypted account the server
  refuses a sync, pull or push, without it (`403 e2ee_required`, which older
  apps show as an error) or with another one (`403 e2ee_wrong_key`, after a
  key change).
- Newer `updated_at` still wins, per row. `SyncPlanner` still orders parents
  first, on the plaintext rows before they are encrypted.
- The client validates rows after decrypting, with core's rules, and keeps its
  own parent checks.
- "At most one active program" moves to the client for encrypted accounts, as
  an ordinary command.

To test in stage 1: a full chunk of `SYNC_MAX_ROWS` encrypted rows fits the
server's `SYNC_MAX_BODY_BYTES` (8 MiB), or the planner also chunks by size;
and a pull split over several responses never loses a child row that arrives
before its parent.

## Server

- Next Flyway migration (V18 when this was written): table `encrypted_rows`
  (`user_id`, table, `id`, `updated_at`, `deleted_at`, `enc`, `seq`), with
  `ON DELETE CASCADE` from `users`, the `sync_seq` trigger, and the same
  newer-wins rule. A newer row or tombstone replaces `enc` as well.
- Every write takes `lockUser`, as today.
- A size limit per `enc` value and a storage quota per account, since the
  server can no longer validate content.
- `403 e2ee_enabled` from MCP, `/api/v1/commands`, the REST routes for
  training data and `/api/v1/export`. Existing API and MCP tokens and OAuth
  grants are revoked when encryption is turned on.
- Every new route goes in `openapi.yaml` and gets a body limit.
- The id of a copied catalogue exercise is derived from its name, so the server
  can guess which exercises got their own rest time. Accepted.

Unchanged: push, offline use, Health Connect, password reset, feedback (not
encrypted) and the in-app AI, which still sends data to the user's own AI
provider. The admin view can no longer count an encrypted account's finished
workouts.

## Turning it on and off

The server's plaintext is deleted only once it holds an encrypted copy of every
row, so an interruption loses nothing.

1. The device creates the key, the user saves it, the device syncs.
2. The account enters the state `migrating`. Plaintext writes from other
   devices are refused.
3. The device pulls everything from cursor 0, so that it also has the server's
   tombstones, then uploads every row and tombstone encrypted. Its local
   tombstones alone may not cover them all.
4. The server checks that every plaintext row has an encrypted version at least
   as new, then deletes the plaintext in one transaction.
5. Other devices are asked for the key. App versions without support get an
   error and must be updated.

The user can cancel while `migrating`: the encrypted rows are dropped and the
plaintext is still there. Turning it off is the same path backwards, from a
device that has the key.

Plaintext in old backups stays until the backups rotate out. The privacy page
must say so.

## Told to the user before turning it on

- Own AI agents over MCP and scripts against the API stop working.
- The server export goes away.
- A password reset does not bring the data back without the recovery key.
- A Wear watch without a paired phone cannot be used.

## Stages

Nothing is visible to users before stage 3. UI strings are English and Swedish.

| PR | Content | Needs |
| --- | --- | --- |
| 1 | Crypto and protocol in `core`, test vectors, builds for every target, the two tests above | |
| 2 | Server: table, account states, turn on and off, refusals for MCP, API and export | 1 |
| 3 | Android: turn on and off, key entry and storage, Wear through the phone | 2 |
| 4 | Web, on an origin separate from the landing page | 2 |
| 5 | iPhone and Apple Watch | 2 |
| 6 | Privacy page, threat model, manual, `docs/decisions.md` | 3 to 5 |

For the crypto, the proposal is
[cryptography-kotlin](https://github.com/whyoleg/cryptography-kotlin)
**0.5.0**, built with Kotlin 2.2 (0.6.0 needs Kotlin 2.3). Its build for iOS
and watchOS with this repository has not been tried.

## Open questions

Build on the proposal unless the owner says otherwise.

- A client-side export of the user's own data? Proposal: yes, in stage 3, so
  export does not just disappear.
- Purge old server backups when someone turns it on? Proposal: no, they rotate
  out as usual.
- A local MCP bridge later? Proposal: wait until someone misses it.
- An own origin for the web app? Proposal: yes. What exists only in the
  browser must be synced or moved first.
