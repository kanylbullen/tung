### Routines

A `Routine` is a saved workout template: `RoutineExercise` rows in `position`
order, each with `targetSets` and a nullable `targetReps`. "Save as routine"
(summary, and the workout detail's menu) takes the logged sets per exercise:
`targetSets` is how many there were, `targetReps` the most common rep count
(`core.routineTarget`). Saving the same workout twice makes two routines.
**Nothing a workout does writes to its routine** (issue #217), so a workout
started from one offers what fits: core's `workoutMatchesRoutine` over
`workoutSlots` (the logged exercises in order with their set counts, kept
1–20) and the routine's exercises with their target sets; weights and reps
do not count. A match offers nothing to save; a workout that differs offers
**Update “Push day”** (asks first, `UpdateRoutineFromWorkout`, see
"Commands") and **Save as new routine**; a workout not started from a
routine, or whose routine is gone, keeps "Save as routine". The summary, the
workout detail's menu (ui's `RoutineSaveChoice`, `observeWorkoutRoutine`)
and the web's summary and workout page (`web/routines/RoutinesModel.kt`,
`routineSave`) decide it the same way. `RoutineUpdateFlowTest`.
**Starting** a routine (`StartRoutine`, core's `CommandRules.startRoutine`) creates a workout with
`routineId` set, the routine's exercises in order and `targetSets` unticked
sets each, filled by `core.routineStartSets`: the existing pre-fill rule at
each set's own position, so set 1 gets last session's set 1, set 2 last
session's set 2; past the end of last session a set repeats the one before
it, and with no history at all the sets start at 0 kg × `targetReps`
(`core.addedExerciseSets`, which `add_exercise` uses, is the same rule with
no target reps). Start
also sets `lastUsedAt`, which orders Home's Routines section and the Routines
tab. There is at most one workout in progress, so `start` returns that one
instead of creating a second, and the Start buttons are disabled while it
exists; `RoutineRow`'s Start is also disabled for a routine with no exercises.
`Workout.routineId` is indexed but deliberately **not** a foreign key:
deleting a routine (which cascades to its `RoutineExercise` rows) never
touches history.

**A routine's muscles.** Every routine row (Home's group, the Routines tab)
carries a small body (`MuscleHeatMap` at 44 dp, `RoutineRow(muscles = …)`)
and the routine's page the body at 140 dp with a line of its most worked
muscles: data's `routineMuscles(exercises, index)` (`data/RoutineMuscles.kt`)
is core's `muscleBreakdown` over the catalogue with each exercise's
`targetSets` as its sets, so a routine with 4 × squat and 3 × curl shows
quads over biceps; `RoutineDao.observeRoutineExerciseLinks` gives every
routine's exercises in one query for the lists, computed on
`Dispatchers.Default` in `RoutinesViewModel` and `HomeViewModel`. A screen
reader hears "Muscles: quads, glutes, chest" (the row's top three; the page
names them all with percentages). `RoutineMusclesFlowTest`.

**The Routines tab** (`Routes.ROUTINES`, `RoutinesScreen` in the `ui/` module,
with its ViewModel and back handling from `TungNavRoot`; the routine page is
`RoutineDetailScreen` the same way) is
the second of the bottom bar's tabs, Home · Routines · Exercises · History ·
Progress,
switched with `navigateToTab` (`saveState`/`restoreState`, like the others):
the Programs row on top, then every routine by last use, each with Start and
its detail behind a tap; routine and program details are pushed on top of the
tab, so back returns to it. Home keeps its Routines section, the three most recently used
(`HomeViewModel.HOME_ROUTINES`), and "Today"; its
"All" switches to the tab, and so does the Assistant's "Save program".
**"+ New routine"** in the tab's top bar opens `RoutineNameDialog` and runs
`CreateRoutine(name)` (`CommandRules.createRoutine`: an empty routine, stamped
and dirty), then opens the routine's detail, which says "Add exercises with
+ Exercise" until it has one.

**Selection mode** (issue #79, `RoutinesViewModel`): a long press on a row
starts it with that routine selected (the row's long-press action is labelled
"Select" for a screen reader); a tap then toggles a row, which is
`selectable` (announced as selected) with a checkbox where Start was: the
Start buttons are hidden while selecting. The top bar becomes ✕, "3
selected", "Select all" (until all are) and a delete icon; ✕ or back leaves.
The selection is in the ViewModel's `SavedStateHandle`, so it survives
rotation and process death, and a routine that disappears drops out of it.
Delete asks once (`DeleteRoutinesDialog`, shared with Settings → Data):
"Delete 12 routines?", "Your workout history is kept.", and, when any of
them is a program day, "3 program days that use them go too."
(`RoutineRepository.programDaysUsing`); then one `DeleteRoutines` with the
ids, one transaction and one sync.

**Editing a saved routine** (routine detail, `ui/routines/RoutineDetail*`),
each a command:

- **"+ Exercise"** opens the workout's picker with a routine target
  (`PickerTarget.Routine`, route `routine/{id}/add`); a tap runs
  `AddRoutineExercise`, appended last (`maxPosition + 1`) with 3 target sets
  and no target reps unless the command says otherwise. That picker has no
  "Suggested" section: its reasons are about today's workout.
- **Target sets** −/+ in the row (`AdjustTargetSets`, 1–20). **Target reps**:
  tapping the row's "8 reps per set" / "No target reps" opens the reps sheet
  (`repsSpec`, minimum 1) for `SetTargetReps`; "Clear target reps" in the
  row's menu sets null.
- **Remove** in the row's menu (`RemoveRoutineExercise`): tombstone, delete,
  and the positions after it close up, in one transaction.
- Move up/down, rename and delete as before. An edit never touches a workout
  already started from the routine, except that Log set there reads the
  target sets live (`WorkoutDao.routineTargetSets`).
- **Start** (issue #81): a primary Start button at the top of the page, the
  same `StartRoutine` as the row's Start on Home and the Routines tab, then
  the workout opens (`popUpTo(HOME)`, so back lands on Home). Disabled while
  a workout is in progress (`RoutineDetailUiState.canStart`, from
  `observeActiveWorkout`) or while the routine has no exercise.
  `RoutineStartFlowTest`.

### Programs

A `Program` is an ordered list of routines with a `mode`: `"fixed"` (each day
on chosen weekdays) or `"rotating"` (day 1, 2, 3 in order, whatever the date);
`core.ProgramMode` reads the key. Its days are `ProgramDay` rows: a
`routineId`, a `position`, and `weekdays`, a bitmask of ISO weekdays with
Monday in bit 0 (`core.weekdaysToMask`/`maskToWeekdays`), so one day can fall
on several weekdays; it is kept but unused in rotating mode. Both foreign keys
of `ProgramDay` cascade: deleting a program deletes its days, and deleting a
routine removes the days that used it, because a day without a routine has
nothing to start. `ProgramRepository` closes the position gap when a day is
removed, so rotating days keep counting 1, 2, 3. At most one program is
`isActive`: `ActivateProgram` (`CommandRules.activateProgram`) deactivates every other program in
the same transaction. The mode is chosen at creation and switched on the
program's screen ("Mode", the same two radio rows as the new-program
dialog, `ProgramModeChoice`) with `SetProgramMode`; days, their order and
their weekdays are kept, so switching back restores the schedule.

Home's "Today" shows only while a program is active and has days.
`core.suggestedDay` picks the day: fixed mode, the first day by position whose
weekdays include today, else null and Home says "Rest day" with no Start;
rotating mode, the day after the last completed one by position, wrapping to
the first, and the first when nothing is completed or the completed day is
gone. "Last completed" is the latest *finished* workout whose
`Workout.programDayId` is a day of this program
(`ProgramDao.observeLastCompletedDayId`). Starting from Today, or from the
"Choose another" sheet that overrides the suggestion, runs
`StartRoutine(routineId, programDayId)`, so the workout records
both ids. `start_routine` refuses a day that is gone (removed on another
device, with the sync landing between the card's drawing and the tap):
nothing opens, and Home says so in a snackbar ("That day is no longer in the
program.", `HomeMessage.DAY_GONE` over `HomeViewModel.messages`); the card
follows Room and already shows the program as it is now. A rest day has no
Start and is unchanged. `programDayId` is indexed and, like `routineId`, **not** a foreign
key: removing a day or deleting a program never touches history. "Today" is
`LocalDate.now(container.clock)`: the system clock in the app, a settable
one (`FlowTestApp.today`) in the flow tests. Programs are reached from a row
at the top of the Routines tab (`ui/routines/Program*` in the `ui/` module, built by `TungNavRoot`; weekday names come from `weekdayName`, `java.time` on Android and `NSDateFormatter` on iOS).

