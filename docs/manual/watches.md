## Wear

`wear/` is the Wear OS app (Compose for Wear OS 1.4, minSdk 30, Galaxy Watch 4
and later). Same `applicationId` as the phone (`io.github.kanylbullen.tung`;
the Data Layer only pairs apps with the same id and signing key), its own
namespace `io.github.kanylbullen.tung.wear`, `standalone = true`. It depends
on `data/` and builds its own `TungContainer` (`TungWearApp`, a `TungHost`
and WorkManager `Configuration.Provider`). Install and pairing: `wear/README.md`.

**Two modes, chosen automatically** (`WatchMode.kt`, from the token store):

- **Standalone** when the watch has a server token. Its own Room database is
  the log; `WatchViewModel` uses `LocalWatchBackend`: the state is
  `WatchStateSource` over the watch's database (so "Last time" is the
  watch's own history, which after a sync is the phone's too), and every tap
  goes through `LocalWatchCommands`, which turns it into a core `Command` for
  the shared `CommandHandler`. Routine target sets, one workout in progress
  and finish semantics are therefore the phone's. View state is kept as the
  phone's workout screen keeps it: the current-set selection in a
  `WearSelectionHolder`, the rest timer in the watch's `RestTimerController`
  (DataStore + alarm, `RestAlerts` buzzes once per rest). Sync is the
  phone's: `SyncWorker` periodic while signed in, after `FinishWorkout`, a
  moment after any other change, and when the app comes to the foreground,
  plus every 30 s in a workout while it is on screen (no push reaches a
  watch; see "Sync", "Triggers"), over whatever network the watch has.
  Each sync that carried a change up also tells the paired phone to sync
  (`/tung/sync`, issue #249), so a finish on the watch ends the workout on
  the phone without waiting for push or the phone's periodic sync; an open
  workout screen there sees the workout's `endedAt` and leaves for the
  summary (`ActiveWorkoutViewModel`, `FinishedElsewhereFlowTest`), or, when
  the workout is gone (finished there with no logged set, or discarded),
  leaves as an unsaved finish does.
- **Companion** when it has no token: v0, unchanged. The watch mirrors the
  phone over the Data Layer (`PhoneLink`) and sends it commands. Without a
  paired phone it shows the hint to open the phone or link the watch.
- **Both available:** standalone wins and the Data Layer state is ignored;
  the watch and the phone then meet through the server. Two exceptions read
  the phone's DataItem anyway: the server to link to (below), and **the
  default rest** (#228): the phone publishes its Settings → Training value
  as `WatchWorkoutState.defaultRestSeconds`, and while the watch app is on
  screen `followPhoneDefaultRest` (`TungWearApp`) stores it as the watch's
  own, since the setting is not synced and the watch has no screen for it.
  A watch with no paired phone keeps its own value (90 s). **The weight
  unit** goes the same way (`WatchWorkoutState.weightUnit`,
  `followPhoneWeightUnit`; see "Weight unit").

**Linking** (no password on the wrist): Settings, from the start screen
(`ui/SettingsScreen.kt`, `AccountViewModel`), shows the account, "Sync now"
with the last sync and "Sign out", or the way in. The server is normally the
one the phone publishes in its Data Layer state (`WatchWorkoutState.serverUrl`,
filled by the phone's publisher), offered as "Link to <host>"; otherwise a
list of recent servers (`SyncSettings.recentServers`) and a text field, where
a bare host means https (`checkWatchServerInput`). Then a six-digit number pad
(`ui/LinkCodeScreen.kt`, `LinkCodeInput`) whose sixth digit claims the code
the phone's Settings → Devices shows ("Link a watch"), through
`SyncAccount.signInWithCode`.

**Protocol** (`core/.../core/wear/WatchProtocol.kt`, JSON, shared by both
sides) for companion mode: the phone writes a `WatchWorkoutState` as the
DataItem `/tung/active_workout`; the watch sends a `WatchCommand` as a message
to `/tung/cmd`. State is a **DataItem** because the Data Layer syncs and keeps
it: a watch that was out of range, or just started, reads the latest state
with no request. Commands are **messages** because they are actions, not
state: a DataItem would replay or coalesce them. Messages are not queued, so a
failed send shows "Phone not reachable" and the watch keeps its optimistic
change (`wear/.../Optimistic.kt`) until the phone's next state replaces it.
Standalone mode applies no optimistic change: the command runs locally and
the next state shows what it did.

**Log set and Add set on the watch** (issue #64, both modes): Log set only
ticks (`log_set` without `add_next`). With every set ticked the state carries
`WatchWorkoutState.addSetWorkoutExerciseId` (`WatchStateSource`: the watch's
touched exercise, which after a Log set is the one logged, else the exercise
whose sets changed last, by `core.stickyAction`), and that exercise's page
shows "Add set" under "All sets logged" (`logButton`, `WatchLogButton`; the
pager turns to it). **Every** exercise page whose sets are all ticked offers
Add set for itself, even while another exercise still has an open set (the
state's field only says where the pager goes), so no page says "All sets
logged" without a way to add one. A tap sends `WatchCommand.AddSet(workoutExerciseId)`:
`AddSet` on the phone (`WearCommandHandler`) or the watch (`LocalWatchCommands`),
and the new set becomes the selection. Both are additive: an older watch
ignores the field, an older phone leaves it out and drops the unknown `add_set` message as one
that does not parse. Optimistic:
logging the last open set offers Add set at once; Add set waits for the state.

**Phone side** (`app/.../wear/`): `WearSyncService` (a `WearableListenerService`,
started by the system on a message) syncs on a standalone watch's
`/tung/sync` (above), and hands a command's JSON to `WearCommandHandler`,
which applies it through `WorkoutRepository`/`RoutineRepository` and
`RestTimerController`, checks every set id against the workout in progress and
drops repeated `commandId`s, then publishes once. `WearStatePublisher` (on
`TungApp`, started from `TungApp.onCreate` when Play services is present)
writes `WatchStateSource`'s state (data's, the same builder a standalone
watch uses) as the DataItem on change, debounced 100 ms and skipped when
nothing changed, with the phone's server URL in it.

**Limitations.** The publisher only runs while the phone app's process does;
the DataItem keeps the last state when Android kills it, and the service
restarts the process for the next command. The phone's workout screen does
not see a companion watch's selection (its rest it does: see "One rest on both devices"). The phone's
`WearCommandHandler` still writes through the repositories' wrappers rather
than a `CommandExecutor` of its own (its rules are the same `CommandRules`;
an executor built with `StartedBy.WATCH` would replace it, a follow-up). The watch asks for the notification permission once, the first time a
workout is on screen (Wear OS 4+), for its Ongoing Activity and "Rest over".

**One rest on both devices** (issue #215). A rest is two numbers, so a phone and a watch share
one the same way in both modes (in companion mode the phone owns it: the watch only sends commands): each keeps its own stored rest and alarm (so both buzz at the
end) and the numbers travel; **the owner is whoever changed it last**. Companion mode already
was so (the phone's state carries `rest`, `SkipRest`/`AddRest30` go to the phone); what was
missing is that the phone's workout screen follows a change made by someone else:
`ActiveWorkoutViewModel` collects `RestTimerStore.observe(workoutId)` and takes over a running
rest that differs, except one it wrote itself (its writes echo back through the
same store, possibly after a newer value was set). **Standalone mode** (both devices have the
workout through the server): the watch follows the rest in the phone's state
(`PhoneRestFollower`, from `PhoneStateHandler`, so with the app closed too; core's pure
`followPhoneRest`, only for the workout the watch has in progress, and taken again after
`PhoneWorkoutSyncWorker` brought the workout), and sends every change of its own rest to the
phone as the additive `WatchCommand.SetRest(workoutId, rest?)` (`shareRestWithPhone`, core's
`restToSend`; not when the phone already has that rest, which is what stops an echo; the
phone's `WearCommandHandler` keeps it only for its workout in progress). An older phone drops
the command. `RestShareTest` (core and wear).

**Add exercise** (both modes). The finish page, and an empty workout's only
exercise page, have "Add exercise" when `WatchWorkoutState.addable` is not
empty (`WatchStateSource`: up to eight exercises from the latest 30 finished
workouts, most recent first, none already in the workout, names in the
device's language; the list is kept for the workout in progress and an empty
one is not kept, so a first sync that brings history is picked up). Additive:
an older phone leaves the list out and gets no button. A tap sends
`WatchCommand.AddExercise(exerciseId)` (`add_exercise`), which is `AddExercise`
on the phone and the watch, appended with last time's set count, its first set
current. Exercises never trained are not offered: add those on the phone and
sync.

**Jumping between exercises** (issue #219): a tap on an exercise's name opens
`ExerciseListScreen`, the workout's exercises with "done/total sets" (the one
holding the current set in the accent, Add exercise at the end when there is
something to add). A tap sends `SelectSet` for its first open set, if any, and
asks the pager for that page (`jumpToPage` in `WatchApp`, taken and cleared by
`WorkoutScreen`); the pager's follow-the-current-set effect skips its first
run so it cannot undo the jump. Swiping between pages still works. The first
page's left-edge swipe is Wear OS's dismiss and closes the app.

**Round screens** (issue #84). Every list is a `RoundList`
(`ui/RoundList.kt`: `TimeText`, vignette, position indicator, and the
responsive padding of `rememberListPadding`, 5.2 % of the width at the sides
and at the top and bottom what a full-width chip needs to keep its ends on
the circle, `RoundGeometry.chipTopInset`); body text in a list is `ListText`,
inset further. The screens that are not lists (the set's numbers, the adjust
screen, the rest countdown, the link pad) size themselves by the screen's
diameter (`screenDiameter()`), not the font scale. `RoundScreensTest` draws
every screen at 192 dp and 227 dp round under Robolectric and asserts that
each control lies on the circle (`RoundGeometry.fitsInCircle`, a chip's
ends counted as round); its PNGs land in `wear/build/reports/round-screenshots/`.

**File boundaries.** Watch code only in `wear/`; the protocol only in
`core/.../core/wear/`; what both devices share in `data/`; the phone's
companion code only in `app/.../wear/` plus the service in the manifest and
the publisher on `TungApp`. The watch never reaches Room directly; everything
goes through a command.

## Apple Watch

`iosApp/TungWatch/` is the Apple Watch app (watchOS 10+): SwiftUI screens over
the static framework **TungWatchCore**, which the `data` module builds for
`watchosArm64` (arm64_32, the watches before Series 9), `watchosDeviceArm64`
and `watchosSimulatorArm64`, exporting `core`. Compose Multiplatform has no
watchOS, so the screens are Swift; everything below them is the shared code.

- **One object, `watch/TungWatch`** (data's `watchosMain`): the iPhone's
  `IosContainer` with `startedBy = watch` (database, settings, Keychain,
  sync, the rest timer's notification), and the Wear watch's standalone rules,
  `WatchStateSource` and `LocalWatchCommands`, which live in data's
  `commonMain` for that reason (each takes the exercise's name as a function
  and the rest timer as a `RestTimerStore`). Swift calls `observe`,
  `observeAccount`, the commands (`logSet`, `addSet`, `setWeight`, …) and
  `link`; callbacks come on the main thread.
- **What is Apple's in data** is split per platform: `appleMain` holds what
  iPhone and watch share (formerly `iosMain`), `iosMain` and `watchosMain`
  the two calls that differ (`platformVendorId`, `platformRestBuzz`: UIKit and
  AudioToolbox on the iPhone, WatchKit on the watch). The database tests are
  `appleTest`, so they run on both simulators.
- **Local first, linked by a code.** The watch logs without an account; Settings
  → "Link to your account" claims a code from the phone's Settings → Devices,
  as a Wear watch does, at `TungWatch.DEFAULT_SERVER_URL` unless another server
  is typed (core's `checkWatchServerInput`). It then syncs while the app is in
  front. No WatchConnectivity companion mode, no `HKWorkoutSession` (the app is
  not kept alive in a workout), no complication and no heart rate yet.
- **Screens**: the start screen (Start workout, routines, Settings), the
  workout as vertical pages per exercise (the current set's numbers, tap to
  change them with the Digital Crown along the exercise's ruler; Log set or
  Add set; last time) and a last page (Add exercise, Finish), and the rest's
  countdown over it (Skip, +30 s; a tap on the wrist at its end, else the
  "Rest over" notification). Strings: `Localizable.strings`, the keys
  English, `sv.lproj` Swedish.
- **Build** (a Mac): `xcodegen` in `iosApp/`, then `xcodebuild -scheme
  TungWatch`; its pre-build script runs `:data:embedAndSignAppleFrameworkForXcode`.
  In a debug build, the launch argument `-demo workout` (or `-demo rest`)
  starts a demo routine, for the simulator and screenshots. CI builds it for
  the simulator in the `ios` job and compiles data's watchOS klibs on Linux.
- **Not shipped yet**: the watch app is not embedded in the iPhone app and has
  no App Store Connect record; the bundle id is
  `io.github.kanylbullen.tung.watchkitapp`. Tried only in the simulator.

