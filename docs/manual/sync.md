## Sync

The client half of issue #25, in `data/src/commonMain/kotlin/io/github/kanylbullen/tung/sync/`
and shared by the phone and a standalone watch: the device and a tung-server
exchange changed rows over `POST /api/v1/sync`. The protocol is `core/.../core/sync/SyncProtocol.kt`
(shared with the server, snake_case on the wire, one list per table, a
tombstone is a row with `deleted_at`); the pure rules are next to it:
`SyncPlanner` (what to push, in chunks of at most `SYNC_MAX_ROWS`, parents
first), `SyncApplier` (how a response merges), `checkServerUrl` (https, or
http only to localhost and private IP literals), `SyncState`, `SyncFailure`.

- **Dirty.** All eight entities have `dirty` (default `true`). The one place
  that stamps `updatedAt` (`RoomCommandTx`, which the repositories' wrappers
  go through too) stamps `dirty` with it: inserts get
  the entity default, and every DAO `UPDATE … SET … updatedAt = :updatedAt`
  also says `dirty = 1` (`DirtyTrackingTest` scans the DAO sources for it).
  The seeded catalogue rows are inserted with `dirty = 0` and never pushed;
  setting a catalogue exercise's rest time makes it dirty, and it goes up as
  the user's copy. Only sync clears the flag (`SyncDao`).
- **Tombstones.** `tombstones (tableName, id, deletedAt, dirty)`, `tableName`
  being the wire key (`SyncTable.key`). Every delete path in the repositories
  writes one in the same transaction as the delete, for the row and for every
  row its foreign keys cascade to (`TungDatabase.recordDeletes`): sets,
  workout exercises, workouts (including the discard in `finishWorkout`),
  routines (their exercises and the program days that use them), programs and
  program days. Existing queries never read the table. There is no delete path
  for exercises.
- **One sync** (`SyncClient.syncOnce`, on the platform's IO dispatcher
  (`ioDispatcher`), one at a time; the loop itself is core's `SyncLoop` in
  `core/sync/SyncLoop.kt`, over three seams: `SyncLocalStore` (here
  `SyncStore`), `SyncSession` (the settings and the token) and
  `SyncTransport` (Ktor), so the web runs the same one; `SyncLoopTest`): read the dirty rows and
  tombstones in one transaction, plan, POST each
  chunk with the latest cursor (5xx and I/O errors are retried twice, a 4xx
  never), and apply each response in one Room transaction (`SyncStore.apply`):
  strictly newer wins, equal or older is ignored (a newer local edit stays
  dirty and goes next time), a newer tombstone deletes, a newer row brings back
  a locally deleted one. Rows are upserted parents first (`@Upsert`, never
  REPLACE, which would cascade) and deleted children first; a row whose parent
  is missing, or that lacks a required field with no local row to take it
  from, is skipped; an exercise still in use is not deleted. Then the dirty
  flags are cleared **only for the rows that request carried and only if they
  still have the pushed `updatedAt`**, so an edit made during the request goes
  with the next sync. The cursor is stored after each chunk; while a response
  comes back with `SYNC_MAX_ROWS` rows it pulls again. A 401 clears the token
  and shows "signed out".
- **Triggers** (`SyncAccount`, `SyncWorker`; `enqueueNow`'s one-time work is
  expedited since #253, falling back to an ordinary job out of quota, so a
  push or a watch's nudge is not held back by Doze; below Android 12 that
  shows a silent "Syncing your workouts" notification for the moment it
  runs, `SyncWorker.getForegroundInfo`, channel `sync`, id 3): unique periodic work every 15
  min with a network constraint while signed in (scheduled at sign-in and
  re-asserted at app start), and `enqueueNow` (unique, `APPEND_OR_REPLACE`)
  after `FinishWorkout` from `AppCommandHandler`'s result path
  (`onWorkoutFinished`) and when the app comes to the foreground
  (`ProcessLifecycleOwner`). Every other command that goes through
  (`select_current` aside), and every change a companion watch sends the
  phone (`WearCommandHandler`), calls `SyncAccount.changed` (`onChanged`):
  one sync `CHANGE_SYNC_DELAY_MILLIS` (3 s) after the last change, so
  another device sees a workout in progress, not only a finished one
  (issue #199; `ChangeSyncTest`). It goes through
  `SyncScheduler.enqueueSoon`, which adds nothing while a sync is already
  waiting to start (`WorkManagerSyncSchedulerTest`), so a phone offline for
  a whole workout does not queue a sync per set. A device that may get no
  push, a standalone watch and the phone alike, also syncs while its app is
  on screen: every 30 s in a workout, every 2 min otherwise, backing off to
  5 min without a network (`runForegroundSync` in data, started by `TungApp`
  and `TungWearApp`; `nextForegroundSyncDelay`, `ForegroundSyncTest`). A
  watch's sets reach the phone this way when the watch runs on its own, and
  sooner through the watch's nudge (issue #249): after every sync that carried
  its changes up (`SyncClient`'s `onPushed`, awaited inside the sync so a
  WorkManager job keeps the process, 5 s at most), a standalone watch sends
  the paired phone an empty `/tung/sync` message (`nudgePhone`,
  `PhoneSyncNudge.kt`), and the phone's `WearSyncService` syncs at once inside
  the callback, signed in only, handing a failure to WorkManager
  (`syncForWatch`; `PhoneSyncNudgeTest`, `WatchSyncNudgeTest`). Exponential backoff from 30 s; network and 5xx
  retry, 401 and other 4xx do not. Sign-out cancels both. "Sync now" in
  Settings calls `syncOnce` directly, so the screen sees the result.
  WorkManager is initialised on demand (`TungApp` and `TungWearApp` are
  `Configuration.Provider`s; each manifest removes its startup initializer).
- **Account.** Settings → Account (`ui/settings/AccountScreen.kt`,
  `AccountViewModel`) takes email and password and calls
  `/api/v1/auth/login` or `/register`. **The server defaults to
  `https://tung.xuper.fun`** (issue #67): `BuildConfig.DEFAULT_SERVER_URL`
  in `app/build.gradle.kts`, one line for a self-hoster's fork, read through
  `TungApp.defaultServerUrl` (which `FlowTestApp` overrides with
  `defaultServer`, a closed localhost port, so no test ever reaches the real
  one). With no stored server it is shown read-only at the bottom of the form;
  "Use another server" turns it into the field, and a stored server other than
  the default shows as the field from the start. Signed out the order is
  "Sign in with Google" (when offered), "Or with email and password", the
  fields, Sign in, Create account. **Sign in with Google** (issue #51): the
  ViewModel asks `GET /api/v1/auth/methods` (`SyncAccount.authMethods`) **at
  once when the form shows** (the screen opens, or after signing out), and
  again 600 ms after typing in the server field stops (on
  `Dispatchers.Default` so the pause is real time under Robolectric; a 404
  from an older server means password only), and shows "Sign in with Google"
  only when it names a client id. The list of groups never asks a server.
  `GoogleSignIn` (`app/.../auth/`, made by `TungApp.createGoogleSignIn()`,
  which `FlowTestApp` overrides with `FakeGoogleSignIn`, like
  `createSpeechInput`) gets an ID token for that id from Credential Manager
  (`AndroidGoogleSignIn`: `GetGoogleIdOption`, all accounts, no
  auto-select, a nonce); `SyncAccount.signInWithGoogle` trades it at
  `/api/v1/auth/google` and finishes like `signIn`. "Google linked" under the
  account comes from `SyncSettings.googleLinked`, set at sign-in and
  refreshed from `/me` when Account opens. **Sign in with Apple** (the server's
  since #170) is the same path with `SyncAccount.signInWithApple` and
  `/api/v1/auth/apple`: "Continue with Apple" shows when `/auth/methods` names
  an Apple client id *and* the platform hands `AccountScreen` an
  `appleIdToken` (on iOS `appleIdToken()` in `ui/src/iosMain`, over
  AuthenticationServices; Android has none, so never there). The token's
  audience is the app's bundle id, which the server's `TUNG_APPLE_CLIENT_ID`
  must list after the web's Services ID; "Apple linked" comes from
  `SyncSettings.appleLinked`. The watch keeps the link code. The session token is
  in `EncryptedSharedPreferences` (`sync_token`, excluded from backups because
  its Keystore key cannot be restored), never in DataStore or a log; the URL,
  email, cursor and last result are in the `settings` DataStore
  (`SyncSettings`). Signing in resets the cursor to 0 and marks every row
  dirty, so a new account receives everything; signing out cancels the work,
  forgets the token, calls `/logout` and keeps all local data. A session
  unused for 180 days stops working on the server, which this device sees
  as any 401: signed out, local data kept. Signed in, **"Sign out other
  devices…"** asks first and runs `SyncAccount.signOutOthers`
  (`/auth/logout/others` with `X-Tung-Device`), then says "Signed out 3
  other devices" (`sync_sign_out_others_done`, or "No other devices were
  signed in"); **"Change password…"** shows only while
  `SyncSettings.hasPassword` (the server's `has_password`, set at sign-in and
  from `/me` like "Google linked") and asks for the current password and a
  new one of 8 to 1024 characters (checked here first), through
  `SyncAccount.changePassword`; a wrong current one (403 `wrong_password`) is
  said under its field and never signs out, only a 401 does. Both keep this
  device signed in and change nothing local. `AccountSessionsFlowTest`.
- **Whose data is on the device** (issue #152). `SyncSettings.owner()` is
  the `DataOwner` (core, `core/sync/DataOwner.kt`): the server and the
  **user id from the server's answer** (login, register, Google, Apple, the
  link claim, or `/me` for a device signed in before owners existed, which
  `refreshAccount` backfills), never the email typed. Set after every
  sign-in, kept across sign-outs and account deletion. The rule is core's
  `localDataOnSignIn`: the same server and user id, a first sign-in (no
  owner and no earlier email), or nothing to upload (`SyncDao.hasUserData`)
  sign in as above; another account asks first. An answer without a user
  id (an older server) compares the last sign-in's server and email. `SyncAccount.storeSession`
  then stores nothing, marks nothing and schedules nothing: the session is
  held in memory, `AccountState.otherAccountData` (core's `PendingSignIn`,
  with `unsynced`: `SyncDao.unsyncedCount`, the dirty rows and tombstones)
  names it, and Account shows "This device has workouts from another
  account" (`OtherAccountDialog`) with **Add them to <email>** (the old
  behaviour, the confirm button) and **Delete them** (`SyncStore.wipe`,
  then the sign-in: the new account syncs down); neither is in the accent,
  so deleting is never the default. With unsynced changes a line says how
  many would be lost ("3 changes on this device were never synced…").
  Dismissing it revokes the held token (`/logout`) and changes nothing
  (`resolveOtherAccountData(null)`); leaving Account with it open does the
  same (`AccountViewModel.onCleared` → `abandonPendingSignIn`, on
  `SyncAccount`'s own scope). A process killed meanwhile leaves that token
  unrevoked on the server. `SyncStore.wipe` is one transaction,
  children first, writes **no tombstone** (the rows stay in the account
  they came from), deletes every tombstone, keeps the seeded catalogue and
  sets it back to the seed (no rest time, `updatedAt` 0, not dirty);
  `afterWipe` forgets the last import (`ImportHistory.clear`), the
  assistant's key and settings (`AiSettings.reset`) and a running rest
  timer and its alarm. A device
  with no owner but an earlier sign-in (an install from before #152) falls
  back on that sign-in's server and email, only to ask more: the same
  server and email upload, anything else asks. Health Connect keeps the
  sessions the phone wrote there. **The watch never asks**: a link code
  (`signInWithCode`) as another account wipes the watch's data at once
  when all of it was synced, since a dialog is hard on a wrist; with
  unsynced changes it never wipes: the claim fails with
  `LinkFailure.UNSYNCED_OTHER_ACCOUNT`, the new token is revoked, and the
  watch says "This watch has workouts that were never synced. Link it to
  the account it used before, or sync first." Tests: core's `DataOwnerTest`, data's
  `AccountOwnerTest`, `AccountSwitchFlowTest`.
- **Link codes** (issue #30): a signed-in device asks for a six-digit code
  (`SyncAccount.startLink` → `POST /api/v1/link/start`, the phone's "Link a
  watch") and a device that cannot type a password trades it for its own
  token (`SyncAccount.signInWithCode` → `POST /api/v1/link/claim`, the
  watch). After the claim it is the same as a password sign-in: token stored,
  cursor 0, everything dirty, work scheduled; another account's synced
  data on the watch is wiped first, without asking, and unsynced data
  refuses the claim (above). `SyncSettings.recentServers`
  keeps the last five servers for the watch's server list.
- **Network.** `INTERNET` is each app's only network permission and the
  server URL its only destination. The network security config permits
  cleartext because it cannot express "private IPs only"; `checkServerUrl` is
  that gate.
- **Schema.** Installed phones are upgraded in place and never wiped; a PR
  that needs a wipe is a bug. **Every schema change** (a column, a table, an
  index) raises `TungDatabase`'s `version` by one, commits the new
  `data/schemas/io.github.kanylbullen.tung.data.TungDatabase/<n>.json` (the
  Room Gradle plugin writes it on build; `exportSchema = true`,
  `room { schemaDirectory }` in `data/build.gradle.kts`), adds a
  `MigrationStep` with its SQL to `DatabaseSchema.MIGRATIONS`
  (`data/src/commonMain/.../data/DatabaseSchema.kt`; the platforms'
  `ALL_MIGRATIONS` run it, and every builder registers them all; the test
  reaches a step through `MIGRATION_1_2`/`MIGRATION_2_3`, accessors over
  `ALL_MIGRATIONS` in `TungDatabase.android.kt`, so a new step gets one) and
  a case in `MigrationTest`, which creates the old
  version from its committed JSON with `MigrationTestHelper` under
  Robolectric (the schemas are a test asset directory), runs the migration,
  validates against the new schema and reads the old rows back.
  `everyVersionHasASchemaAndAMigration` fails when a version has no JSON or no
  migration. Version 1 is the schema as it was on 2026-10-20; version 2
  (issue #45) added the Health Connect columns on `workout`; version 3
  (issue #5) added `importSource` and `importBatchId` on `workout` (see
  "Import").

