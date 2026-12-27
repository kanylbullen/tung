### Log set and rest timer

The active workout has a sticky **Log set · Bench press · 80 × 8** button
above the system navigation (always under the thumb, wherever the list is
scrolled). It acts on the **current set** (`core.currentSet`), marked by the
`raised` background on its row, a 3dp accent bar at the row's left edge and
its number in `accentText` (`Tung.colors.accent`; "Current set" as its
number's state description). The rule, in order: an explicit selection
while that set still exists and is un-ticked; else the first un-ticked set of
the exercise the user last touched (ticked, edited, added a set to, or just
added); else the first un-ticked set of the first exercise that has one; no
current set, the button turns into **Add set · Bench press · 80 × 8** (below);
an empty workout has no button. The selection is made by hand: a tap on an exercise's
**header** selects its first un-ticked set ("Log sets of Bench press next"),
a tap on the **number** of any other un-ticked set selects that set ("Make set
2 the current set"); that is how the user switches exercises and runs
supersets. Edits elsewhere (weight, reps, + Set) only move the touched
exercise, so they never override a manual selection. A **tick or Log set**
moves the current set by `core.nextCurrentAfterLogging` and clears the
selection: the first un-ticked set of the same exercise while it has one, else
of the next exercise with one in list order, wrapping. Adding an exercise
makes it current, over a manual selection. The selected set id and the
touched exercise live in the ViewModel's `SavedStateHandle`, so both survive
rotation and process death. **Auto-scroll:** the ViewModel puts a one-shot
`ScrollRequest` (a set or an exercise header, mode `IntoView`, `ToTop` or `Centre`) in
the UI state and the screen carries it out with the `LazyListState`, finding
the index among the list's keys (`listKeys`), then calls `onScrollHandled`.
`IntoView` scrolls only when the item is not wholly between the top bar and
the button: just enough when it is partly visible, else to it with the row
above in view. `Centre` (issue #202) puts the item in the middle of the space
between the top bar and the button, as far as the list can scroll. Requests:
the new set after + Set or Add set (`IntoView`), the new current set after Log
set and when a tick moves it to another exercise (`Centre`), and the new
exercise's header to the top after Add exercise (`ToTop`).

**Adding an exercise** (issue #55) gives it as many sets as it had last
session, pre-filled position by position (`add_exercise` without `sets`, see
"Commands"), so with history nothing opens. **The first time** (no history:
one set of 0 × 0) the weight sheet opens at once for set 1: the ViewModel
sees the one new exercise in the Flow (`noteAddedExercise`; the picker in
`ui/exercises/` runs the command, the workout screen only reacts) and puts a
one-shot `FirstTimeRequest` in the UI state, which the screen turns into an
`EditTarget(firstTime = true)` once the set is on screen, then calls
`onFirstTimeHandled`. That weight sheet's Done writes the weight and opens
the reps sheet for the same set; in this flow only, the reps sheet has
**Sets: 3 · 4 · 5 · 6 · 8** above Done (`SetCountChips`, default 3 =
`DEFAULT_ROUTINE_TARGET_SETS`; radio buttons described "4 sets"), and Done
writes the reps, then one `AddSet(count = n − 1)` so every set is a copy of
set 1 (`finishFirstTime`, after the weight's write). Set 1 stays current.
Dismissing either sheet leaves the one set (with the weight, if the first
sheet was confirmed). The sheet is keyed on its `EditTarget`, so the second
sheet starts fresh. + Set is unchanged. A plan (`ApplyPlan`) that adds
several exercises at once never opens it.
**The weight and reps sheet of an un-ticked set** (issue #200) has two
buttons where it had "Done", which read as if it logged the set: **Save**
(secondary, only writes) and **Log set** (primary: writes, then logs the set
as the button does, `ActiveWorkoutViewModel.saveAndLog`, in one coroutine,
rest timer included). Log set is off while the reps tab says 0, and from
the weight tab of a set without reps it turns to the reps tab. A ticked set's sheet, the first-time flow and the routine's
target reps keep the one "Done". Flow tests confirm with `sheetConfirm`
(`FlowTest`: Save or Done). `LogSetFlowTest.theSheetCanLogTheSet`.
**Weight and reps are two tabs of one sheet** (issue #281,
`TabbedNumberInputSheet`; `NumberInputSheet` is its one-tab form, which the
first-time flow and the routine's target reps keep): it opens on the tab of
the cell that was tapped, a switch writes nothing and keeps each tab's text,
a tab cannot be left while its value is invalid, and Save, Done and Log set
write only the tabs that were shown (so "Apply to all sets" spreads only
those). `LogSetFlowTest.theSheetSwitchesBetweenWeightAndReps`.
Tapping the button executes `Command.LogSet(workoutId, setId)` with the set
the screen shows as current, which runs `CommandRules.logSet`: **it ticks
the set and nothing more** (issue #64; before, logging an exercise's last set
silently added another). With reps 0 it opens the reps sheet instead, like the
tick. The tick on the row is the secondary way: it ticks only, and also starts
the timer. **Add set:** when no un-ticked set is left in the workout, the
button is `core.stickyAction`'s `AddSet` and reads "Add set · Bench press ·
80 × 8" for the exercise last touched (after a Log set, the one just logged;
with nothing touched, the last exercise), showing its last set's numbers. A
tap runs `AddSet` (a copy of that set, as + Set does), clears the selection
and touches the exercise, so the new set is current and scrolled into view
and the next tap is Log set again (`ActiveWorkoutViewModel.addSetFromButton`;
the UI state's `sticky` is `StickyButton.LogSet` or `AddSet`). A routine
workout is the same: after its last target set the button offers Add set,
and Finish stays in the top bar. **Ticking the last set asks what next** (issue #216): a dialog,
"All sets logged", with Finish workout (opens the finish dialog), Add set for
the exercise just logged (`addSetFromButton`) and Add exercise (the picker),
and "Keep training" to dismiss it. It shows once per "all ticked" moment, on
the change from a set left to none, never when a workout opens with every set
ticked; a dismissal stays until a set is added or un-ticked. The sticky Add set
button stays, and the rest timer keeps running behind the dialog. Flow tests
dismiss it with `dismissAllLogged()`; the watch has no prompt yet.
The old behaviour is still on the wire as
`log_set.add_next` (`core.addsNextSet`, never past a routine's `targetSets`,
`WorkoutDao.routineTargetSets` reads the routine live); no client in the
repository uses it.

**The timer state** is `core.RestTimer` (`endsAtMillis`, `durationMillis`,
wall clock); what is left is always `remainingAt(now)`, never a counter. The
active workout's ViewModel holds it and writes it to its `SavedStateHandle`
and, through `RestTimerController`, to DataStore (`settings` file, also the
global default `rest_default_seconds`, 90 s, set in Settings → Training through
`RestTimerController.setDefaultSeconds`) and to an
alarm. A new ViewModel restores it from saved state, else from DataStore,
and drops one that already ended. The rest per exercise is
`Exercise.restSeconds` (null = default, 0 = off), set from the exercise's menu
("Rest timer…", 0–300 s in 30 s steps) as an ordinary update with
`updatedAt`. The countdown sits next to the elapsed time; tapping it shows
Skip and +30 s. **While a rest runs the sticky button counts it down too**
(issue #201): "Rest 0:56" (`workout_rest`) in the secondary style, and the current
set's row says "Next" after its numbers while the rest runs
(`workout_next_set`), so the button never wraps; its
first tap ends the rest (`skipRest`); only the next tap logs, so a double tap
cannot log two sets. Voice "done" and the notification's Log set are
unchanged. Flow tests end a rest with `endRestFromButton()` (`FlowTest`). The menu's other item, "Remove exercise", asks first when
the exercise has a logged set ("Remove Bench press and its 3 logged sets?")
and removes at once when it has none.

**When it ends:** `RestAlarm` sets a one-shot `RTC_WAKEUP` alarm, exact
(`setExactAndAllowWhileIdle`) below Android 12 or when "Alarms & reminders"
(`SCHEDULE_EXACT_ALARM`) is granted, else `setAndAllowWhileIdle`, which may be
late in the background. `USE_EXACT_ALARM` is not used: Play reserves it for
alarm-clock, timer and calendar apps. `RestTimerReceiver` gets the broadcast
and calls `RestAlerts.restOver`: with no activity started (`TungHost.isInForeground`)
and notifications allowed it posts "Rest over" on channel `rest_timer_alert`, **whose own
vibration is the buzz** (the system's path for a notification; the old channel `rest_timer`
had vibration off and the app buzzed itself, which Android dropped for a background
app on some phones, issue #215, and is deleted on first use); otherwise (on screen, or no
notification) the app vibrates itself (`VibratorManager` on 31+, `Vibrator` below) **as an alarm**
(`USAGE_ALARM`, issue #280: Android 13+ drops a background app's vibration of any other
usage). The notification is posted only when no activity is started (`TungHost.isInForeground`). With the workout on screen the countdown
reaching zero calls the same function, so the alert is on time even with an
inexact alarm; it alerts once per `endsAt`. Tapping the notification opens
`TungHost.openWorkoutIntent`: on the phone `MainActivity` with `EXTRA_OPEN_WORKOUT`, which `TungAppRoot` navigates to. No
foreground service. **While a rest runs, the ongoing notification counts down
to its end** (issue #215: title "Rest", `setChronometerCountDown`,
`OngoingWorkout.restEndsAt` from the stored timer, re-posted with the elapsed
time when it ends), so it is visible from another app. **Settings → Training
says when rest alerts can be late** (`AppPlatform.exactAlarms`, Android's
"Alarms & reminders", denied by default for new installs on Android 14+) and
opens the system's page (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`); **the first rest that starts without it asks once** (`ExactAlarmsDialog`, `RestTimerStore.firstTimeAskingForExactAlarms`, `WorkoutPlatform.exactAlarms`). Flow tests allow exact alarms by default (`FlowTest.allowExactAlarms`); a test about the question turns them off. `POST_NOTIFICATIONS` is asked for once, the first time a
workout is on screen on Android 13+ (flag in DataStore,
`RestTimerController.firstTimeAskingForNotifications`, shared with the ongoing
notification); denied, the countdown and the vibration still work.

The DataStore is built in `TungContainer` with `PreferenceDataStoreFactory`,
not the `preferencesDataStore` delegate: the delegate is a process-wide
singleton, and Robolectric makes a new application for every flow test.
It must be at least 1.1.3: in 1.1.1 a read that raced the file's very first
write (a fresh install, e.g. the first workout's `stored` read next to
`firstTimeAskingForNotifications`) threw `FileNotFoundException` when the
write's atomic move landed between the failed open and the `exists` check;
1.1.3 reads again.

**Deleting a set** (issue #81): a swipe to the left on a set row no longer
deletes it; the row settles open with a **Delete** button revealed behind it
(`SwipeableSetRow`, an `AnchoredDraggableState` with `Closed` at 0 and
`Open` at −96 dp, filled with `Tung.colors.danger`), and a tap on the button
deletes. A tap on the open row, a swipe back, a scroll, or a tap on anything
else in the list closes it, and only one row is open at a time
(`WorkoutList`'s `openSetId`; every row and header callback goes through
`closing`). The button is composed only while revealed, so a screen reader
never meets "Delete" on every set; its way to delete is still the custom
action "Delete set" on each part of the row. `SwipeDeleteFlowTest`,
`AccessibilityFlowTest`.

**Discard workout** (issue #81): the active workout's top bar has a menu after
Finish with "Discard workout…", and Home's Resume card the same in a small
menu, both opening `DiscardWorkoutDialog` ("Discard this workout? The sets
you logged are deleted."). Confirming runs `Command.DeleteWorkout` (the
ordinary delete, tombstones included), clears the rest timer and its alarm as
finish does (`ActiveWorkoutViewModel.discard`, `ActiveWorkoutEvent.Discarded`)
and returns to Home; the ongoing notification follows the database and goes.
It is the only way to abandon a workout: Finish keeps the ticked sets or, with
none, discards with the "not saved" toast. `DiscardWorkoutFlowTest`. The
finish dialog says what goes ("3 sets that are not ticked will be removed.",
"1 exercise without sets goes too.", or "Every set is logged.") and its
buttons are short, "Finish" and "Keep training", so they sit side by side.

**A workout logged after the fact** ("you should be able to log a workout
afterwards"). History's top bar has "Log past workout" (a +): a dialog
(`WorkoutTimeDialog`, `ui/common/WorkoutTime.kt`) with the date and the
start as −/+ steps (a day, 15 minutes) and, behind a tap on each,
Material's `DatePicker` (nothing after today) and `TimePicker`; it offers an
hour before now, down to the quarter hour (`defaultPastStart`, from the
container's clock, which `FlowTestApp.today` sets). Confirming runs
`StartWorkout(startedAt = …)`, remembers the workout's id in
`PastWorkoutSettings` (`past_workout_ids` in the `settings` DataStore, not
synced; forgotten once the workout is finished, discarded or gone) and opens
the workout screen. Beside a workout in progress the dialog says "Finish the
workout in progress first." and offers to open it. **Such a workout is past
from its start, whatever its age**: its top bar shows "Sat 31 Oct · 18:00"
instead of the elapsed clock, a logged set starts no rest timer, and the
finish dialog asks how long it lasted (`DurationStepper`: 1 h at first,
−/+ 15 min, 15 min to 6 h, never past now) and finishes with
`FinishWorkout(endedAt = start + duration)`. **A live workout that runs past
`core.isPastWorkout`** (started more than `PAST_WORKOUT_AFTER_MILLIS`, 4 h,
ago; also how another device sees a past one) shows its start and gets the
duration on finish too, but keeps its rest timer; its duration starts at the
elapsed time when that is at most 6 h, else 1 h (forgot to finish).
`core.finishDurationPreset` is the rule, decided once when the dialog opens
so the stepper never appears under the thumb. A finished workout's page has
"Change date and time" in its menu: the same dialog with the duration,
prefilled (at most 24 h, so a longer workout can still change only its date;
day "−" stops at 2000-01-01), running `SetWorkoutTime`; a refusal stays in the
dialog as a line ("That time is in the future."), and unchanged values are
passed through exactly, so saving without a change writes nothing. The ongoing notification of such a workout shows its start
(`setWhen`) without a chronometer. `PastWorkoutFlowTest`.

**A workout with no input for an hour is paused** (issue #261), so a
forgotten one stops counting. Input is any write to the workout, its
exercises or its sets, from any device: the latest `updatedAt` among them
(`WorkoutDao.lastInput` in SQL, `data.lastInputOf` over loaded rows,
`CommandTx.lastInput` for the rules). **Derived, never stored**: core's
`pausedSince(start, lastInput, now)` (`Pause.kt`, `PAUSE_AFTER_MILLIS`, one
hour, fixed; the input is never before the start nor after now), so the
phone, the watch, the web and the iPhone agree with no column and no sync.
Selecting a set, +30 s on the rest or opening a sheet writes nothing and so
does not count, nor does a delete (a tombstone, not an `updatedAt`). While
paused the workout screen's clock stops at the last input, muted, with
"Paused" beside it (one node: "Paused at 30:00: no input for an hour…");
Finish asks for the duration like a past workout's, starting at the last
input plus `PAUSE_FINISH_MARGIN_MILLIS` (5 min, `finishDurationPreset`'s
`pausedSinceMillis`). **`finish_workout` without `ended_at` ends a paused
workout there too** (`CommandRules.finishWorkout`), so the watch, the web, an
assistant and Health Connect's session get the real end. Any input resumes
it; the paused time is not subtracted (that would need a stored column), so
the clock jumps back to the time since the start. A past workout shows its
start and is never called paused. `PauseTest`, `PausedWorkoutFlowTest`.

