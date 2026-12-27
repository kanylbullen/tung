# Optional end-to-end encryption: implementation plan

Status: planned, nothing built. Written 2026-12-27 to be built in six
concentrated pull requests. Delete this file when the last one is merged; the
lasting rules then live in `docs/manual/` and `docs/decisions.md`.

This replaces "Private mode" in `docs/architecture.md` (decided 2026-10-20):
there is no local MCP, no passphrase or passkey, encryption is turned on for an
existing account rather than chosen at sign-up, parent references are inside
the ciphertext, and encrypted rows get their own table.

Read `AGENTS.md` and `docs/manual/` (`sync.md`, `server.md`, `web.md`,
`watches.md`, `traps.md`) before starting a stage. Every stage is its own
concentrated pull request and is reviewed by an independent model, with a
security review with the strongest model for crypto, server and keys.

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
- The server stores a `key_id` and an encrypted check value. The sign-in
  answer and `GET /me` carry both, so a new device can fetch them before its
  first sync and tell that the entered key is right; every sync carries that
  `key_id`.
- Storage: phones and watches keep the recovery key itself, so they can hand
  it to a watch (Android: encrypted with a Keystore key; Apple: Keychain, this
  device only). The browser keeps only the derived key, non-exportable, in
  IndexedDB. An explicit sign-out forgets it; a 401 does not, because a
  password reset revokes every token and would otherwise erase it on every
  device at once.

### Getting the key to a new device

| Device | How |
| --- | --- |
| Phone or browser | The user types or pastes the recovery key |
| Wear OS in companion mode | Not needed: it talks to the phone, not the server |
| Wear OS standalone | A Data Layer **message** from the paired phone (not a DataItem, which persists), acknowledged by the watch and retried until delivered |
| Apple Watch | WatchConnectivity from the iPhone (does not exist yet, must be built) |
| Wear OS without a paired phone | Not supported with encryption in the first version |

### Losing the recovery key

- **A signed-in device still has the key:** it can turn encryption off, or
  change to a new key. Nothing is lost.
- **No device has the key:** the server's rows cannot be read again. A device
  that still has a local log can **reset** the account: after confirming with a
  sign-in session and the account's email, as account deletion does, the server
  deletes the encrypted rows and the device uploads its log, plaintext or under
  a new key. Rows that only the server had are lost, and the app says so.

A device without the key never writes to an encrypted account except through
that reset.

A lost device: "Sign out other devices" stops it syncing, but what it already
has stays on it. If the key may have leaked, change it: a device with the key
runs `migrating` again, from the old `key_id` to a new one, so the server never
sees plaintext.

## Stage 1 spec

These are fixed in stage 1, with test vectors in `core`:

- Recovery key: 16 bytes from the platform CSPRNG, encoded as Crockford Base32
  (uppercase, no padding, big-endian 5-bit groups; the last character carries
  3 bits), 26 characters plus one check character: the first 5 bits of
  `SHA-256("tung-e2ee-check-v1" || key bytes)` in the same alphabet. Typed
  input ignores case, spaces and hyphens, and maps `O` to `0` and `I`/`L` to
  `1`.
- Derived key: HKDF-SHA256 with salt `tung-e2ee-v1` and info `row-key`, 32
  bytes, for AES-256-GCM.
- `key_id`: base64url without padding of the first 16 bytes of
  `SHA-256("tung-e2ee-key-id-v1" || key bytes)`. The encrypted check value is
  AES-256-GCM of `tung-e2ee-check-v1` under the derived key with a random
  96-bit nonce; `/me` and login carry `key_id` and the nonce and ciphertext.
- `enc`: base64url without padding of `version (1 byte) || nonce (12 bytes) ||
  ciphertext with tag`. The format version is 1.
- AAD: `version || key_id || user_id || table_name || id || updated_at ||
  deleted_at`. Variable-length UTF-8 fields are prefixed with a 2-byte
  big-endian length; `updated_at` is 8-byte big-endian; `deleted_at` is a 0/1
  byte followed by 8 bytes when non-null. The same bytes on every platform.
- Plaintext: the row's content fields only (everything except `id`,
  `updated_at` and `deleted_at`, which are outer and bound by the AAD),
  serialized with `SyncJson`'s settings (`encodeDefaults`, `explicitNulls`,
  snake_case); a tombstone is an empty payload.
- Keys are bound to `(serverUrl, userId)` like `DataOwner` and removed on
  explicit sign-out, account switch/"Delete them", wipe and reset. A 401 keeps
  the key. During a key change the old key stays under a pending entry until
  the change completes or is cancelled.

## Wire format and sync

Encryption itself is a wrapper around core's `SyncTransport`
(`core/.../core/sync/SyncLoop.kt`), so Room and the web's IndexedDB do not
change. `SyncLoop` and the clients' UI do:

- Today every 403 except `email_not_verified` becomes `SyncFailure.REJECTED`.
  `e2ee_required` and `e2ee_wrong_key` need their own `SyncFailure` values, and
  each client has to ask for the key when it sees them. `e2ee_migrating` gets a
  retryable failure of its own: clients do not map it to `REJECTED` and do not
  show an error; the next scheduled sync tries again.
- `SyncLoop` turns any exception from the transport into "unreachable" and
  retries. A row that fails to decrypt or validate needs its own failure: the
  whole response is rejected and the cursor is not stored, so no row is skipped
  for good.

- Each row class in `SyncProtocol.kt` gets an optional `enc` field. An
  encrypted row sends only `id`, `updated_at`, `deleted_at` and `enc`; the
  other fields are already optional on the wire.
- `enc` holds a format version, the nonce and the ciphertext of the row's
  JSON. The additional authenticated data binds it to the user id, table, id,
  `updated_at`, `deleted_at`, the format version and the `key_id`.
- Tombstones are encrypted too (an empty payload), so the server cannot make
  up deletions.
- The request carries the `key_id`. For an encrypted account the server
  refuses a sync, pull or push, without it (`403 e2ee_required`, which older
  apps show as an error) or with another one (`403 e2ee_wrong_key`, after a
  key change). While `migrating` between keys, pulls use the old `key_id` and
  the migration upload carries the new one; ordinary pushes are refused.
- Newer `updated_at` still wins, per row. `SyncPlanner` still orders parents
  first, on the plaintext rows before they are encrypted.
- The server's `keepWhenNull` fields (`started_by`, `avg_heart_rate`,
  `max_heart_rate`, `active_calories`, `health_connect_id`, `import_source`,
  `import_batch_id`) move to clients, because the server cannot see them inside
  ciphertext. Before encrypting a pushed row, a client fills each null field
  from its local row; when a newer decrypted row carries null for one, it keeps
  its local value (as `SyncWorkout.toEntity` does today), writes the row dirty
  at `updated_at + 1` if it supplied a missing value, and every device makes
  the same correction. Test in stage 1 with two devices: one has the values,
  the other pushes a newer edit with nulls, and both plus a fresh device keep
  every value.
- The client validates rows after decrypting and keeps its own parent checks.
  The row rules are in `server/.../SyncValidation.kt` today (core only
  validates commands), so stage 1 moves them to core for the server and every
  client to share.
- The server answers with every changed row in one response, as `SyncStore`
  does today. It must stay that way for encrypted accounts: `SyncStore.apply`
  skips a row whose parent is missing and the cursor moves past it, and the
  server cannot order rows by parents it cannot see. Paging would need the
  client to buffer orphans first.
- "At most one active program" becomes a merge rule in core, run after a
  response is applied, not a command (a command only runs where the user taps,
  so two programs activated offline would both stay active). Of the live active
  programs the newest `updated_at` wins, a tie goes to the lowest id; the others
  get `is_active = false`, `updated_at + 1` and dirty. Every device computes the
  same rows. Test that two devices converge.

To test in stage 1: a full chunk of `SYNC_MAX_ROWS` encrypted rows fits the
server's `SYNC_MAX_BODY_BYTES` (8 MiB), or the planner also chunks by size;
and the two-device `keepWhenNull` test above, where a newer edit with nulls
never erases any of the seven fields.

## Server

- Next Flyway migration (V18 when this was written): table `encrypted_rows`
  (`user_id`, `key_id`, `table_name`, `id`, `updated_at`, `deleted_at`, `enc`,
  `seq`), primary key `(user_id, key_id, table_name, id)`, with `ON DELETE
  CASCADE` from `users`, the `sync_seq` trigger, and the same newer-wins rule
  filtered by `key_id`. A newer row or tombstone replaces `enc` as well.
- Every write takes `lockUser`, as today.
- A size limit per `enc` value and a storage quota per account, since the
  server can no longer validate content. While a migration or key change runs,
  the quota counts the target set only (plaintext or the new `key_id`), so both
  copies can coexist for an account near its quota.
- `403 e2ee_enabled` from MCP, `/api/v1/commands`, the REST routes for
  training data and `/api/v1/export` when encryption is on. While `migrating`,
  refused writes on every route (sync, commands, REST, MCP) answer
  `403 e2ee_migrating`, which clients retry later instead of treating as an
  error. When migration starts, API and `mcp:` tokens and OAuth grants are
  revoked, and no new ones can be made. They share `api_tokens` with the app's
  logins: keep every `session` and `watch` token, or the migrating device is
  signed out and forgets the key it just made.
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
2. The account enters the state `migrating`. Every plaintext write on every
   route (sync, REST, commands, MCP) is refused with `403 e2ee_migrating`,
   including from the migrating device; only the encrypted migration upload is
   accepted. The tokens revoked here stay revoked if the user cancels.
3. The device pulls everything from cursor 0, so that it also has the server's
   tombstones, then uploads every row and tombstone encrypted. Its local
   tombstones alone may not cover them all.
4. The server checks that every plaintext row has an encrypted version at least
   as new, then deletes the plaintext in one transaction.
5. Other devices are asked for the key. App versions without support get an
   error and must be updated.

While `migrating`, any active `session` token of the account may cancel, on
any phone or web sign-in, including a new sign-in; `watch`, API and MCP tokens
may not. It needs no key and works when the device that began the migration is
lost. Cancel rolls back to the state before the migration and drops rows only
from the migration: turning on drops the encrypted rows and keeps the
plaintext; turning off drops the plaintext upload and keeps the encrypted rows;
a key change drops the new key's rows and keeps the old ones.

`GET /me` reports the `migrating` state. Phone and web show it in Settings →
Account with a **Cancel** button, so a migration abandoned by a lost device is
visible and can be cancelled from another signed-in session.

Turning it off is the same path backwards, from a device that has the key:
there `migrating` accepts only the migrating device's plaintext upload, and the
encrypted rows are deleted once the plaintext covers them all.

A key change uploads rows with the same `updated_at` as before, which the
newer-wins rule would ignore. So `encrypted_rows` is keyed by `key_id` too: the
new key's rows are written beside the old ones, and the old ones are deleted
when the new set covers them all (or the new ones, on cancel). All reads and
the newer-wins comparison filter on the request's `key_id`. While the change
is `migrating`, `GET /me` and the sign-in answer carry both the old and the new
`key_id` and check value; after cutover they carry only the new one, and on
cancel only the old. The migrating device keeps the old key until the change
is complete or cancelled.

Plaintext in old backups stays until the backups rotate out. The privacy page
must say so.

## Told to the user before turning it on

- Own AI agents over MCP and scripts against the API stop working.
- The server export goes away; export moves to the device (stages 3 to 5).
- A password reset does not bring the data back without the recovery key.
- A Wear watch without a paired phone cannot be used.

## Stages

Nothing is visible to users before stage 3. UI strings are English and Swedish.

| PR | Content | Needs |
| --- | --- | --- |
| 1 | Crypto, protocol, row validation and the active-program rule in `core`, the new sync failures, test vectors, builds for every target, the tests above | |
| 2 | Server: table, account states in `/me`, turn on, turn off, cancel, change key, reset, refusals for MCP, API and export | 1 |
| 3 | Android: turn on and off, key entry and storage, Wear through the phone, client-side export, Account shows `migrating` with Cancel | 2 |
| 4 | Web, on an origin separate from the landing page, client-side export, Account shows `migrating` with Cancel | 2 |
| 5 | iPhone and Apple Watch, client-side export | 2 |
| 6 | Privacy page, threat model, manual, `docs/architecture.md` | 3 to 5 |

For the crypto, the proposal is
[cryptography-kotlin](https://github.com/whyoleg/cryptography-kotlin)
**0.5.0**, built with Kotlin 2.2 (0.6.0 needs Kotlin 2.3). Its build for iOS
and watchOS with this repository has not been tried.

## Open questions

Build on the proposal unless the owner says otherwise.

- Purge old server backups when someone turns it on? Proposal: no, they rotate
  out as usual.
- A local MCP bridge later? Proposal: wait until someone misses it.
- An own origin for the web app? Proposal: yes. What exists only in the
  browser must be synced or moved first.
