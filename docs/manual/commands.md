## Commands

Everything that changes training data is a **command** (`core/command/`,
package `io.github.kanylbullen.tung.core.command`): `Command` is a sealed
interface of plain data classes (`StartWorkout`, `AddExercise`, `SetWeight`,
`LogSet`, `FinishWorkout`, `ApplyPlan`, `SaveRoutine`, `CreateProgram`, …),
each carrying only what its caller knows. The app's buttons call them today;
the REST API, the MCP tools, voice and camera will call the same ones, so a
button and an MCP call cannot drift apart. A new input is a translator from
its signal to commands, never a new path into the database
(`docs/architecture.md`, "One command surface").

- **The rule: a ViewModel never calls a repository for a mutation.** It calls
  `container.commands.execute(command)` (a `CommandHandler`). Reads stay on
  the repositories' Flows. Where a ViewModel needs an id back (the new set to
  scroll to, the started workout to navigate to) it takes it from
  `CommandResult.Done.ids`, under the keys in `CommandIds` (`id(key)` reads
  one). View state stays in the ViewModel: the rest timer, the selection and
  the touched exercise, scroll requests. That is why `LogSet` takes the set
  the screen shows as current, and why the ViewModel selects a set itself
  (`SelectCurrent` exists for other callers and only resolves).
- **One handler.** Core's `CommandExecutor` (`core/command/CommandExecutor.kt`)
  is the `CommandHandler` on every platform; `data/AppCommandHandler.kt`
  (module `data/`, so the phone and a standalone watch run the same one)
  and the server's `ServerCommandHandler` only wrap it with what is theirs
  (below). It runs `validate(command)` first (pure, in core: weight 0–999
  kg, reps 0–999, planned sets 1–50, a routine's target sets 1–20 and
  target reps 1–999 (or none), `add_exercise.sets` and `add_set.count`
  1–20, rest 0–3600 s, weekday 1–7, no blank names or ids, no empty plans)
  and returns `Rejected(reasons)` without touching anything when it fails.
  A new mutation = a new `Command` data class, a name in `CommandNames`, a
  branch in `validate`, a function in `CommandRules` and a branch in the
  executor's `perform` (the `when`s are exhaustive, so the compiler points
  at them).
- **One rule, in core (issue #87).** The rules live in
  `core/command/CommandRules.kt`, one function per command over a storage
  interface, `CommandTx` (`CommandStore.kt`: the live rows as
  `ExerciseRow`/`WorkoutRow`/`WorkoutExerciseRow`/`SetRow`/`RoutineRow`/
  `RoutineExerciseRow`/`ProgramRow`/`ProgramDayRow`, `previousSession`,
  `routineTargetSets`, `activePrograms`, `programDaysUsing`, inserts, the
  one-column updates and the deletes, one row each: a parent is deleted only
  after the rules deleted its children; `ensureExerciseRow` for an extended
  entry's row, `setRest` where a server makes the user's copy of a catalogue
  exercise), so that the phone, the server and later a web or iOS client
  cannot drift apart. `CommandExecutor(store, resolver, startedBy)` is the
  handler: `validate`, then one `CommandStore.transaction { }` in which it
  resolves names (`resolveRef`, `resolvePlan`, `resolveRoutinePlan`:
  anything unknown is `NeedsAnswers` and nothing is written), makes the row
  an extended-catalogue entry resolves to (after checking the workout or
  routine exists, so a refusal makes no row; `ExerciseCandidate` carries
  the muscle group and equipment for it) and runs the rule. The stores:
  `data/RoomCommandStore` (`db.transaction` over `RoomCommandTx`, the
  DAOs, stamping `updatedAt` and `dirty` as every write does, a tombstone
  per delete; `WorkoutRepository.commandStore()`) and the server's
  `command/ExposedCommandStore` (`lockUser` first, `ExposedCommandTx`
  stamping `GREATEST(now, updated_at + 1)`, deletes as tombstones, and a
  rollback of any result that is not `Done` as a guarantee). Ids come from
  the rules, time from the store, `startedBy` from the executor (`phone`,
  `watch`, `agent`). What the wrappers do: `AppCommandHandler` asks for the
  sync and Health Connect after `finish_workout` (`onWorkoutFinished`);
  `ServerCommandHandler` caps names for the REST API (`MAX_COMMAND_NAME`)
  before anything runs and wakes the user's other devices after a commit
  (`ChangeNotifier`). The rules are strict on every platform (an id that
  does not exist is `Rejected`, `log_set` refuses a set with 0 reps, which
  every client already guards: the app opens the reps sheet instead, and
  finishing a finished workout leaves it as it is) and write only what
  changes (the same target reps, mode, active state or rest again writes
  nothing). `CommandRulesTest` (core, over `MemoryCommandTx`) is where the
  rules are tested and `CommandExecutorTest` (over `MemoryCommandStore` and
  a `CandidateResolver`) what the executor adds; `LogSetCommandsTest`,
  `AddExerciseCommandsTest`, `RoutineEditingCommandsTest`,
  `DirtyTrackingTest` and the server's `CommandTest` guard the stores.
  `WorkoutRepository`'s write functions (`startOrResumeWorkout`,
  `addExercise`, `addSet`, `logSet`, `updateWeight`, `finishWorkout`, …),
  `RoutineRepository`'s (`start`, `saveFromWorkout`, `createFromPlan`,
  `create`, `rename`, `delete`), `ProgramRepository`'s (`create`,
  `activate`, `delete`, `addDay`, `removeDay`, `toggleWeekday`) and
  `ExerciseRepository`'s (`createExercise`, `setRestSeconds`) remain as the
  Room-side entry for callers that are not commands (the companion watch's
  `WearCommandHandler`, the import, tests) and run the same rules over
  `RoomCommandTx` in a transaction of their own; on the server
  `WorkoutStore.finish`/`delete` (the REST routes) do too, so
  `POST /workouts/{id}/finish` and the command are one rule.
  `ExerciseRepository.getOrCreateExtended` (the import's row for an
  extended entry) is the one exercise write outside them.
- **Exercises by reference.** A command names an exercise with an
  `ExerciseRef`: `ById` (the picker), `ByKey` (`bench_press`), `Extended`
  (an extended-catalogue id; the handler creates the row the first time) or
  `ByName` (words from a voice or a model). Resolution is core's
  (`resolveRef`, `resolvePlan`, `matchExerciseName`) over an
  `ExerciseResolver`, an interface core defines and the app implements in
  `data/AppExerciseResolver.kt` over Room, `core.json`'s names in every
  language (so "Bänkpress" resolves on an English phone) and the extended
  catalogue. **Only an exact name resolves** (after
  `normalizeExerciseName`: the picker's normalisation plus punctuation as
  spaces), and only when one exercise has it; a row beats an extended entry
  of the same name. Anything else is `NeedsAnswers` with up to five
  suggestions, never a guess.
- **`ApplyPlan(WorkoutPlan)`** applies a whole dictated or recognised workout:
  every exercise is resolved first, and if any is unknown nothing is written.
  Then one transaction (`CommandRules.applyPlan`): the workout in
  progress or a new one, the exercises appended in order, the planned sets,
  nothing ticked. A number the plan leaves out comes from the pre-fill rule
  (`plannedSetValues`). `SaveRoutinePlan(RoutinePlan)` does the same for a
  routine.
- **`AddExercise(workoutId, exercise, sets)`**, wire `add_exercise` with an
  optional `sets` (1–20): that many sets, else as many as the exercise had
  last session (`previousSessionSets` in the app, `lastSessionIn` on the
  server), at least one; each pre-filled at its own position by
  `core.addedExerciseSets` (the rule of `routineStartSets`: last session's set
  at that position, past its end the set before, 0 × 0 with no history).
  Nothing ticked. **`LogSet(workoutId, setId, addNext)`**, wire `log_set`
  with an optional `set_id` (default: the current set by the default rule)
  and an optional `add_next` (default false): it ticks the set and nothing
  more. With `add_next = true` it also adds the next set after the
  exercise's last (a copy of it, never past a routine's target sets,
  `core.addsNextSet`) and returns it as `addedSetId`: the behaviour before
  issue #64, kept for clients that want it. Every client in the repository
  (button, tick, notification, watch, voice) sends the default; the sticky
  button's Add set is a separate `AddSet`. **`AddSet(workoutExerciseId, count)`**, wire `add_set` with
  an optional `count` (1–20, default 1): that many sets, each a copy of the
  one before, in one transaction; `setId` is the first added set. Both are
  core's `CommandRules` (see "One rule, in core").
- **`CreateRoutine(name)`** makes an empty routine (only a non-blank name;
  returns `routineId`), to be filled with `AddRoutineExercise`;
  `SaveRoutinePlan` refuses an empty plan, so this is how a routine starts
  from scratch. Wire name `create_routine`.
- **A workout logged after the fact.** `StartWorkout(startedAt)` (wire
  `start_workout.started_at`, epoch millis, optional) starts the new
  workout then instead of now; the workout in progress is still returned
  instead of a second. `FinishWorkout(endedAt)` (wire
  `finish_workout.ended_at`) ends it then; without one a paused workout
  (`core.pausedSince`) ends at its last input plus five minutes. **`SetWorkoutTime(workoutId,
  startedAt, endedAt)`**, wire `set_workout_time`, moves a workout: a
  finished one needs `endedAt` (start ≤ end, at most
  `MAX_WORKOUT_DURATION_MILLIS`, 24 h), one in progress takes none; it
  writes only when a time changes (`CommandTx.setWorkoutTimes`: Room's
  `WorkoutDao.setTimes`, the web's `WebCommandTx`, the server's
  `ExposedCommandTx` with `GREATEST(now, updated_at + 1)`). Every rule
  refuses a start or end more than `WORKOUT_CLOCK_SKEW_MILLIS` (60 s) ahead
  of the store's clock, and `validate` one before `EARLIEST_WORKOUT_MILLIS`
  (2000-01-01). No schema change: the times are the columns there were.
- **Routine and program editing**: `RenameRoutine`, `DeleteRoutine`,
  `MoveRoutineExercise`, `AdjustTargetSets`, `AddRoutineExercise` (resolved
  like `AddExercise`: an unknown name is `NeedsAnswers`; returns
  `routineExerciseId` and `exerciseId`), `RemoveRoutineExercise`,
  `SetTargetReps` (null clears it; on the wire `target_reps` is required, so
  clearing is explicit), and for programs `SetProgramMode` next to the day
  commands. Wire names: `add_routine_exercise`, `remove_routine_exercise`,
  `set_target_reps`, `set_program_mode`.
- **`UpdateRoutineFromWorkout(workoutId, routineId)`**, wire
  `update_routine_from_workout` (issue #217): the routine becomes what the
  workout logged, with `save_routine`'s targets (`CommandRules.updateRoutineFromWorkout`):
  the exercises in workout order, one target set per logged set, the most
  common reps. It keeps its id, name and `lastUsedAt`, so program days and
  past workouts still point at it; an exercise that stays keeps its row
  (the first of that exercise, written only where position or targets
  change), a new one gets a row, one left out is deleted with a tombstone,
  all in one transaction over the existing `CommandTx` (no store change).
  Refuses a workout without a logged set; returns `routineId`.
- **`DeleteRoutines(ids)`**, wire `delete_routines` with `routine_ids`
  (issue #79): 1–500 non-blank ids (`MAX_DELETE_ROUTINES`), a duplicate
  counts once. Each routine goes as `delete_routine` takes it (its exercises
  and the program days that use it, a tombstone for every row; workouts
  started from it stay), all in **one transaction**
  (`CommandRules.deleteRoutines`, so the phone and the server do the same).
  Returns `deletedCount` (a number as a string, like every id value). An id
  that is gone is skipped and not counted; a list in which none of the ids
  exists is `Rejected`, as `delete_routine` rejects a missing id. Callers:
  the Routines tab's selection mode and Settings → Data's "Delete routines
  from the last import" (both ask `RoutineRepository.programDaysUsing` how
  many program days go, before).
- **`CommandNames` are stable.** Each command has a snake_case wire name
  (`log_set`, `apply_plan`, …): the future REST route and MCP tool name.
  Clients and saved prompts outside the repository will call them, so a name
  never changes once it exists, like a catalogue key; rename the Kotlin class
  freely, but add a new command rather than rename a wire name. The
  `CommandIds` keys are stable for the same reason. `CommandNamesTest` fails
  when a command has no name (the commands are nested in `Command` so it can
  list them with plain Java reflection).

