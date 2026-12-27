## Ongoing workout and push

Issue #34; the design is `docs/architecture.md`, "The ongoing workout and push".

- **The ongoing notification** (`data/.../ongoing/`). `OngoingWorkoutNotifier`
  follows a `Flow<OngoingWorkout?>` and posts one ongoing notification
  (`setOngoing`, `CATEGORY_WORKOUT`, channel `workout_in_progress`, low
  importance, silent, id 2; "Rest over" is 1) while it has a workout, and
  cancels it on null (finished or discarded). No foreground service. Title
  "Workout in progress"; body from core's `ongoingStatus`: "Bench press · set
  3 of 5" for the current set by the default rule of `core.currentSet`
  (no selection: the notification cannot see the screen's), counted against
  the routine's target sets or, without a routine, the sets there are (the
  Live Update's chip shows that set's numbers, so the body names it too);
  **paused** (no input for an hour, see "Log set and rest timer"), the title
  is "Workout paused", `setWhen` the last input, no chronometer and no Live
  Update request; the notifier re-posts itself when the hour runs out, and
  sets `PauseAlarm` (inexact, `setAndAllowWhileIdle`) to that moment, whose
  broadcast (`OngoingWorkoutReceiver.ACTION_REFRESH`) has
  `TungHost.refreshOngoingWorkout` re-post it when the process was gone
  (the watch overrides it with its Ongoing Activity's `refresh`);
  only a workout with no set at all says "0 sets logged"; and with every set
  ticked "Bench press · all sets logged"
  (`OngoingStatus.AllLogged`, for the exercise Add set goes to: the one whose
  sets changed last, `lastTouchedByTime`, else the last); elapsed time by `setUsesChronometer` + `setWhen(startedAt)`. The
  phone's source is `ongoingWorkouts(...)` over the repositories, built as
  `container.ongoingWorkout` and started in `TungApp.onCreate`, so it shows
  whoever started the workout: this phone, a companion watch, or a sync that
  brought one from the server. Nothing is posted without `POST_NOTIFICATIONS`.
  **On Android 16 (API 36) the phone's notification is a Live Update.** The
  phone's `TungContainer.ongoingWorkout` builds the notifier with
  `liveUpdate = true`, and on 36 and above it calls
  `setRequestPromotedOngoing(true)` and `setShortCriticalText` (androidx.core
  1.17.0, which needs compileSdk 36). Nothing else changes: the standard
  template it already uses is one of the promotable styles (standard,
  BigText, Call, Progress, Metric), it is ongoing, has a title and a channel
  above `IMPORTANCE_MIN`, so title, body, chronometer and the three actions
  stay as they are, and the system shows it at the top of the shade and the
  lock screen and as a chip in the status bar. The chip's text is the current
  set's numbers, `OngoingWorkout.chipText` ("80×8": `ongoing_chip_set` over
  `logSetWeightKg` and `logSetReps`, the weight as `formatWeightIn` writes it
  in the device's unit (`OngoingWorkout.weightUnit`, "Weight unit"),
  no spaces because the chip is 96 dp and shows a text whole only under seven
  characters: "100×10" fits, "22,5×12" is cut to what fits), and nothing when
  that set has no reps or every set is ticked (the chip then shows the icon).
  While it is on, the notifier debounces its source by `DEBOUNCE_MILLIS`
  (100 ms, like `WearStatePublisher`), since the chip follows every weight
  and reps edit of the current set and the system drops posts over its rate
  limit; below 36 and on the watch the source is collected as before. The phone's manifest
  declares `POST_PROMOTED_NOTIFICATIONS` (granted by default, revocable in
  Settings; revoked, the system ignores the request and the notification is
  the ordinary ongoing one). **Below 36 neither call is made**: the compat
  builder writes both into the extras on every API level, so the guard is in
  the notifier, and `OngoingNotificationFlowTest` (SDK 34) asserts the extras
  carry no request. **The watch never asks**: its chip is its Ongoing
  Activity, and Wear OS 6 is Android 16, so the API level alone would not keep
  it out; `liveUpdate` defaults to false and the watch's manifest has no such
  permission. `OngoingWorkoutTest` (data) covers the chip's text; seeing the
  chip needs an Android 16 phone with a dogfood build.
- **Actions.** Tap opens the workout (`TungHost.openWorkoutIntent`). **Log
  set** is a broadcast to `OngoingWorkoutReceiver` (in data's manifest) with
  the set the notification showed; it runs `Command.LogSet` through
  `container.commands`, no UI, and does nothing if that set is no longer
  open, so a stale notification cannot tick the wrong set. Like every
  `log_set` it adds no set. A current set with
  0 reps makes Log set open the workout instead (like the tick opening the
  reps sheet); it starts no rest timer. **Add set** replaces Log set when
  every set is ticked (`OngoingWorkout.addSetWorkoutExerciseId`): a broadcast
  (`ACTION_ADD_SET`, the workout exercise) that runs `Command.AddSet` and is
  ignored when stale (the workout is over, the exercise is gone, or a set is
  open again). **Finish** opens
  `TungHost.finishWorkoutIntent`: on the phone `MainActivity` with
  `EXTRA_FINISH_WORKOUT`, and `TungAppRoot` hands the workout screen a
  one-shot request that opens its finish dialog; it never finishes silently.
- **`Workout.startedBy`** (`core.StartedBy`: `phone`, `watch`, `server`,
  `agent`, `web`). Each command path stamps its own when it creates a workout:
  `AppCommandHandler` gets it from `TungContainer(startedBy = …)` (`phone`,
  `watch` on the watch), the phone's `WearCommandHandler` stamps `watch`, the
  server's command handler `agent` (REST commands and MCP tools); `server`
  is reserved. Synced as the additive, nullable `started_by`; a null from a
  peer never erases a stored value (app `SyncMapping`, server `COALESCE`). The
  notification's sub-text says "Started by your assistant" for `agent`.
- **The watch** (`wear/.../WatchOngoing.kt`): `WatchOngoingActivity` runs the
  same notifier over the state the watch shows (`watchOngoing(state)`, pure:
  the watch's own database standalone through the shared `LocalWatchBackend`,
  the phone's DataItem in companion mode while the process lives) and
  attaches an androidx.wear `OngoingActivity` in `decorate`. No actions there.
  `WatchExercise.targetSets`, `WatchWorkoutState.startedBy`,
  `addSetWorkoutExerciseId` (for "all sets logged") and `lastInputAt` (the
  pause; additive, an older phone leaves it out and the watch never pauses)
  carry what it needs.
  **With the watch app closed** (issue #247; Wear OS never bridges a phone's
  ongoing notification): `PhoneStateListenerService`
  (`wear/.../PhoneStateListener.kt`, a `WearableListenerService` on
  `DATA_CHANGED` for `/tung/active_workout`) is started by the system on the
  phone's state change, which runs `TungWearApp.onCreate` and so the
  notifier. `PhoneStateHandler` decides: companion mode posts the phone's
  state at once (`OngoingWorkoutNotifier.showNow`, synchronously, since a
  process with nothing running may be frozen before the collector posts);
  standalone mode never shows the phone's workout, and when the phone's
  workout id is not the watch's own active one it enqueues
  `PhoneWorkoutSyncWorker` (5 s after, since the phone pushes ~3 s after a
  change; one for another workout replaces it, one for the same is kept),
  which syncs, posts from the watch's own database
  (`WatchOngoingActivity.refresh`) and retries with linear backoff from 10 s
  while the ids still differ, at most `PHONE_SYNC_ATTEMPTS` (4: about 5, 15,
  35 and 65 s). A set logged on
  the phone within the same workout asks for no sync. `PhoneStateListenerTest`.
- **Push transports** (`data/.../push/`). The server only ever sends an empty
  "sync now"; receiving one on either transport calls
  `SyncAccount.requestSync()`. `core.selectPushTransport` (pure) picks: FCM
  when Play services are available and the build has a Firebase app
  (`FirebaseApp.getApps`), else the chosen or first UnifiedPush distributor,
  else none (periodic sync). `PushRegistrar` (started by `TungApp`, never by
  the watch) refreshes on app start and every sign-in, registers the FCM
  token or UnifiedPush endpoint with `POST /api/v1/push/endpoints` under the
  device id, follows `onNewToken`/`onNewEndpoint`, and deletes the endpoint
  in `SyncAccount.signOut` before the token is forgotten (`beforeSignOut`).
  Settings → Devices shows the transport and offers "Choose UnifiedPush distributor"
  when several are installed. `TungFirebaseMessagingService` and
  `TungUnifiedPushReceiver` (connector 2.5.0) are in data's manifest.
- **Firebase is optional at build time.** `firebase-messaging` comes through
  the Firebase BoM in `data/`; the `com.google.gms.google-services` plugin is
  declared `apply false` at the root and applied by `app/` and `wear/` **only
  when their `google-services.json` exists**. Without it Firebase has no app
  and FCM is off; the open-source build compiles and runs. Never commit a
  `google-services.json` (gitignored); how to add one: `server/README.md`,
  "Push".
- **`X-Tung-Device`** (`core.sync.DEVICE_HEADER`): every sync request and
  push registration carries the device's stable random id
  (`SyncSettings.deviceId()`, DataStore, kept across sign-outs), so the server
  never wakes the device that made a change. The `settings` file is in
  Android's backup, so the id is stored with the device's `ANDROID_ID`
  (`installFingerprint`, never backed up) and **a restore onto another phone
  starts a new id** and forgets the cursor and the push keys
  (`PUSH_DEVICE_KEYS`, checked by `PushDeviceKeysTest`; issue #156,
  `DeviceIdTest`; on iOS `identifierForVendor`); an id from
  before this adopts the current fingerprint. A restore is signed out anyway
  (the token is not backed up).
- **Server trigger** (`server/.../push/`): after a successful write by a
  client (a sync that carried rows, a REST command or MCP tool with a `Done`
  result except `select_current`, the REST writes) `ChangeNotifier.changed(user,
  device)`; `PushService` debounces 2 s per user, sends to every other active
  endpoint (one in flight per endpoint), revokes on 404/410 and logs and
  drops other failures. A request without the header counts as a client of
  its own. `UnifiedPushSender` POSTs `{"type":"sync"}`, behind
  `EndpointGuard` at registration and at every send (https only, and no
  loopback, link-local, private, CGNAT or multicast address, literal or
  resolved, unless `TUNG_PUSH_ALLOW_PRIVATE=true`; `ServerConfig.pushResolver`
  is the DNS seam tests replace), no redirects, at most 1 KiB of the answer
  read, 5 s in all; `FcmSender` uses the
  HTTP v1 API with a hand-rolled service-account JWT; FCM is off without
  `TUNG_FCM_SERVICE_ACCOUNT_JSON`. `ApnsSender` (the iPhone, transport
  `apns`, endpoint the device token in hex) POSTs a silent background push
  `{"aps":{"content-available":1}}` to `/3/device/{token}` over HTTP/2 with
  a hand-rolled ES256 provider token (kept 50 minutes, dropped on a 403
  `ExpiredProviderToken`); 410 or `BadDeviceToken`/`DeviceTokenNotForTopic`/
  `Unregistered` revokes. APNs is off without `TUNG_APNS_KEY`,
  `TUNG_APNS_KEY_ID` and `TUNG_APNS_TEAM_ID` (`TUNG_APNS_TOPIC`,
  `TUNG_APNS_SANDBOX`; `server/README.md`, "Push").

## Health Connect

Issue #45; the design is `docs/architecture.md`, "Health Connect". The phone
only: the watch's `TungContainer` gets no gateway, and the server never talks
to Health Connect, it stores what the phone syncs.

- **Where it lives.** `data/.../health/`: `HealthConnectGateway` (interface:
  `availability`, `permissions(access)`, `hasPermissions(access)`, the
  permission sheet's `ActivityResultContract`, `writeSession`, `readVitals`),
  `AndroidHealthConnectGateway` (the real one, over
  `androidx.health.connect:connect-client:1.1.0`, the stable release, which
  needs compileSdk 36), and
  `HealthConnectRecorder`, which does the work. `FakeHealthConnect` is in
  the `data-fixtures` module. `TungContainer(createHealthConnect = …)` is the seam:
  `TungApp` passes `::AndroidHealthConnectGateway`, the watch nothing (null),
  `FlowTestApp` the fake. The pure parts are in core, `core/health/`:
  `HEALTH_CONNECT_SEGMENTS` (catalogue key → `HealthSegmentType`, named after
  `ExerciseSegment.EXERCISE_SEGMENT_TYPE_*`; data maps each entry to the
  library's constant in an exhaustive `when`, and
  `HealthConnectSegmentTypesTest` builds a strength-training record with every
  type, because Health Connect throws on a segment the session type does not
  allow), `planHealthSession` and `aggregateVitals`.
- **Two opt-ins**, `health_connect_write` and `health_connect_read` in the
  `settings` DataStore (`HealthConnectSettings`), both off by default and not
  synced: Settings → Health Connect (`ui/settings/HealthConnectSection.kt`, one
  call in `HealthConnectSettingsScreen`) has a switch for each, which turns on only after
  Health Connect's permission sheet granted its permissions
  (`WRITE_EXERCISE`; `READ_HEART_RATE` + `READ_ACTIVE_CALORIES_BURNED`, all
  declared in the phone's manifest) and shows off when a permission was
  revoked. Unavailable or outdated Health Connect: no switches, a hint.
  `HealthPermissionsActivity` is the privacy text Health Connect opens
  (`ACTION_SHOW_PERMISSIONS_RATIONALE`, and the `VIEW_PERMISSION_USAGE` alias
  on Android 14+); the manifest also has the `<queries>` entry for
  `com.google.android.apps.healthdata`.
- **When.** `AppCommandHandler`'s `onWorkoutFinished(workoutId)` (null when the
  workout was discarded) → `TungContainer.workoutFinished`: the recorder runs
  first, then the sync request, so what it stored goes up in the same sync.
  Only `FinishWorkout` through the phone's `CommandHandler`; a companion
  watch's finish (`WearCommandHandler`) and a workout finished elsewhere and
  synced here are not written or read.
- **Write.** One `ExerciseSessionRecord`, `EXERCISE_TYPE_STRENGTH_TRAINING`,
  titled with the routine's name or "Workout" (data's
  `health_session_title`). Tung keeps no time per set, so the interval is split
  evenly into one slot per logged set in workout order; a set whose exercise
  has a type becomes a segment over its slot with its reps, **a set without
  one is left unsegmented** (no `OTHER_WORKOUT` filler).
- **Written once.** The record id goes into `Workout.healthConnectId` through
  `WorkoutRepository.setHealthConnectId` (`WHERE healthConnectId IS NULL`,
  stamps `updatedAt` and `dirty`), and nothing is written for a workout that
  has one, from this phone or synced from another. The recorder is behind a
  mutex, and the record's `clientRecordId` is `tung:workout:<id>`, so even a
  crash between the insert and the update cannot make a second session.
  A workout logged after the fact writes its session for the interval it
  was given; moving it later (`set_workout_time`) does not rewrite a
  session already written.
- **Read.** Heart-rate samples and active-calories records over
  `[startedAt, endedAt]` (paged); core's `aggregateVitals` takes the rounded
  mean and the max of samples inside the interval in 20–300 bpm, and calories
  prorated by overlap, summed per source app with the largest source winning
  (two apps often write the same burn). Stored with
  `WorkoutRepository.setVitals` (a null keeps a column). Read once, right
  after finishing: heart rate a watch syncs into Health Connect later is not
  picked up.
- **Columns.** `Workout.avgHeartRate`, `maxHeartRate`, `activeCalories` (kcal),
  `healthConnectId`, all nullable (Room version 2, `MIGRATION_1_2`). Synced as
  `avg_heart_rate`, `max_heart_rate`, `active_calories`, `health_connect_id`,
  additive and nullable like `started_by`, and like it **a null from a peer
  never erases a stored value** (app `SyncMapping`, server `keepWhenNull`, i.e.
  `COALESCE`). Server: `V9__health.sql`, validated in sync (20–300, 0–20000,
  an id of at most 200 characters), shown by `WorkoutDto` (REST, export) and
  MCP's `history`; `PUT /workouts/{id}` does not take them and leaves them.
  The workout detail shows "Heart rate 128 avg · 171 max · 342 kcal" as one
  muted line when there is anything.
- **Tests.** Core: `HealthConnectSegmentsTest` (the slots) and
  `HealthConnectSegmentsCatalogueTest` (every mapped key is a catalogue key), `HealthVitalsTest`. Data: `MigrationTest`,
  `HealthConnectRecorderTest` (write once, the routine title, vitals, no
  opt-in, a revoked permission, unavailable), `SyncMappingHealthTest`,
  `HealthConnectSegmentTypesTest`. Server: `HealthColumnsTest`, and MCP
  history in `McpTest`. Flows: `HealthConnectFlowTest`.

