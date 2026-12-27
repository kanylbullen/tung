### Home

`ui/home/` in the `ui/` module (`TungNavRoot` builds `HomeViewModel` with today, the zone and the rest timer's clearing from `TungServices`, so the ViewModel has no `java.time` or `RestTimerController` of its own): the wordmark (`Tung.numbers.wordmark`: Archivo at its widest
and heaviest, `archivoWideFamily()` in `ui/theme/Type.kt` (the `ui/` module), which only the wordmark
and the hero number use), then, once there is a finished workout, **"Last
7 days"** (`ThisWeekSection`): a rolling week, the seven days ending today,
so a Monday never shows an empty week after a busy one. Their volume as the
hero number (`Tung.numbers.hero`, 64 sp, smaller for a longer number), "3
workouts · 41 sets" (or "No workout in the last 7 days · The 7 days before
2 430 kg", from `ThisWeek.lastWeek`), "Best of the last 12 weeks" in the
accent when it is, the muscles those sets worked as the small body
(`MuscleHeatMap` at 112 dp over core's `muscleBreakdown`, like the
summary's), and the seven days as bars (`WeekStrip`: today last, a trained
day in the accent scaled to the biggest day, an empty day a short mark,
today outlined; one semantics node naming the trained days). The numbers
are core's `thisWeek(sets, today, zone)` (`core/progress/ThisWeek.kt`,
`ThisWeekTest`: every day present, workouts counted once per day, logged
sets only, the date in the zone, and `bestOfRecentWeeks` = strictly more
volume than each of the eleven seven-day spans before, at least one of
which had a workout; the web's Home uses the same), computed in
`HomeViewModel` on `Dispatchers.Default` from
`WorkoutRepository.observeProgressSets()`. Then Resume (with its menu) while
a workout is in progress, "Today" when a program is active, the three
routines as one raised group (`RoutineRow(compact = true)`: a 56 dp row with
an outlined 40 dp Start), Recent workouts, and the Assistant's row. **A
workout almost always starts from a routine**, so with routines the way to
an empty one is a secondary "Start an empty workout" at the bottom of the
routine group, and the big "Start workout" is there only while there is no
routine (`FlowTest.homeStartButton` matches either). **An empty workout
offers the routines** ("Or start a routine instead", up to five with an
exercise, most recently used first, `ActiveWorkoutViewModel.routineChoices`):
a Start there is `switchToRoutine`, which deletes the empty workout and runs
`StartRoutine`, so there is never a second workout in progress; not offered
for a workout logged after the fact (`EmptyWorkoutRoutineFlowTest`). **A
routine row says when it was last done first** ("Last: 6 days ago · 3
exercises", the when in the text colour and never the part a narrow row
cuts), and the routine's page says it too, above Start. **A routine's name on a row is `RoutineName`**
(`ui/common/RoutineName.kt`, the routine rows and the workout rows):
everything up to the last `core.ROUTINE_NAME_SEPARATOR` (" · ", the one
constant the import builds names with) is drawn muted, so an imported
"Skokloster Gym · JT2 dag 1" reads as its day, and when the line is too
narrow it is the muted group that is cut, never the day ("Your Adap… ·
Full Body Workout"; with no room for three ems of the group, the day
alone). A `Layout` of three texts measures each part's intrinsic width,
the pure `routineNameWidths` (`RoutineNameWidthsTest`) shares the line,
the parts sit on one baseline, and the whole name is one semantics node
(`clearAndSetSemantics`), so a screen reader hears it entire and a test
finds it as one string (`RoutineNameFlowTest`, which also renders the
day-alone case). A workout's row (`WorkoutRow`, shared with History) is
titled with the routine it was started from, else its first two exercises,
else "Workout", with the short date (`shortLocalDate`, "Thu 22 Oct"),
duration and exercise count muted under it and the volume on the right; `WorkoutSummaryRow` carries the routine's name
and the first two exercises' names and keys as SQL subqueries (a query
result, not an entity: no schema change). The date stays its own text node,
which is how the flow tests find a workout.

### Settings

Home's gear opens `settings`, a list of groups (issue #67): calm list rows,
each a title and a one-line live summary (`SettingsScreen` and its read-only
`SettingsViewModel`; Health Connect's line comes from
`HealthConnectViewModel`). A row opens `settings/<group>`
(`SettingsGroup`, `settingsGraph` in ui's `TungNavRoot`; the health group
only where `AppPlatform.healthSettings` exists); each group page is a `SettingsPage` (top bar, back, scrolling
column). The screens and their ViewModels are in `ui/.../ui/settings/`, except
Health Connect's section and ViewModel, which are in `app/.../ui/settings/`
with `Screenshots.kt` (the feedback picker's reading and scaling); the routes
are `TungNavRoot`'s, and the pickers, Credential Manager and the build are
app's `AndroidPlatform`:

| Group | Route | Summary | What is there |
|---|---|---|---|
| Account | `settings/account` | "Signed in as …" / "Not signed in" | `AccountScreen` + `AccountViewModel`: the server (default, see "Sync", "Account"), sign-in, sync status, Sync now, Sign out, "Change password…" (only with a password), "Sign out other devices…" and "Delete account…" (see "Server", "Account deletion" and "Sessions") |
| Devices | `settings/devices` | the push transport, or "Link a watch once signed in" | `DevicesScreen` + `DevicesViewModel`: "Link a watch" and push (needs an account; signed out, a hint and "Go to Account") |
| Training | `settings/training` | "Default rest 1:30 · kg" | `TrainingScreen`: the default rest (−/+ 30 s, 0–300 s), "My equipment" (`EquipmentSection`, issue #65), and the weight unit, kilograms or pounds (see "Weight unit") |
| Assistant | `settings/assistant` | the model, or "Not set up" | `AiSection` |
| Health Connect | `settings/health` | "Writing workouts", "Off", … | `HealthConnectSection` |
| Data | `settings/data` | "Last import 21 Oct" | `ImportSection` (import's `onDone` pops back here): import, "Undo last import", "Delete routines from the last import (N)" |
| Feedback | `settings/feedback` | "Report a bug or suggest a feature" | `FeedbackScreen` + `FeedbackViewModel`: Bug or Idea, the text, up to three screenshots from the photo picker (`readScreenshot` in `Screenshots.kt` scales one over 1.5 MB or 2000 px to JPEG), Send through `SyncAccount.sendFeedback`; signed out, a hint and "Go to Account". `FeedbackFlowTest` |
| About | `settings/about` | "Version 0.1.0 · dogfood" | `AboutScreen` in `SettingsGroups.kt`: version and build type (`BuildConfig`), AGPL-3.0 with the source link, the catalogue's credit (core CC0, free-exercise-db Unlicense) |

A section's own composable keeps its logic and has no title of its own: the
page's top bar names it. Flow tests go in through `openSettingsGroup`,
`useServer` and `leaveSettings` (`FlowTest`).

### Weight unit

Settings → Training chooses **kilograms or pounds**. It is a display choice
and nothing else: **every weight is stored, synced, sent to the server and
passed in commands and MCP in kilograms**, whatever the unit, so no schema,
protocol or server change came with it, and two devices may show different
units of the same log. The choice is `WeightUnitSettings` (data,
`weight_unit` in the `settings` DataStore, kilograms stored as no key,
`container.weightUnitSettings`), **not synced**, like the other Training
settings, and kept across sign-outs and an account switch's wipe.

- **core, `WeightUnit.kt`** (pure, `WeightUnitTest`): `WeightUnit` (`KG`,
  `LB`, `key`, `fromKey`: unknown is kilograms), `KG_PER_LB` (0.45359237,
  exact), `kgToUnit`, `unitToKg`, `weightInUnit`, `formatWeightIn` (to
  hundredths: 100 kg is "220,46" lb), `maxWeightIn` (999 kg is 2 202.42 lb, rounded up so 999 kg's "2202,42" is
  accepted, the kilos then clamped to 999)
  and `parseWeightToKg(text, unit, currentKg)`. **A weight typed in pounds is
  kept to a millionth of a kilo** (`unitToKg`; a kilo weight is typed to a
  hundredth), so it reads back exactly as typed: 225 lb is 102.058283 kg and
  shows "225", never "225,01". **Confirming a sheet unchanged keeps the
  stored kilos** (`parseWeightToKg` with `currentKg`): 82.5 kg reads
  "181,88" lb, and saving that unchanged must not write 82.4993.
  `parseWeight(text, unit)` and `stepWeight(value, steps, scale, unit)` take
  the unit for their limits; the value they handle stays in it.
- **The scales in pounds** (`Ruler.kt`): `LB_WEIGHT_RULER`, 2.5 lb to 50
  (labelled every 10), then 5 lb (a 2.5 lb plate a side, labelled every 25)
  to 1 100 lb; `LB_DUMBBELL_WEIGHT_RULER`, 1 lb to 20, then as the other. A
  tap jumps to the nearest 10 lb. `weightRulerFor(equipment, unit)` picks.
- **ui:** `TungNavRoot` provides `LocalWeightUnit` (ui's `common/Labels.kt`)
  from the setting, and every screen reads it: `localWeight(kg)` and
  `localVolume(kg)` are composable and convert (`localWeight(kg, unit)` and
  `localVolume(kg, unit)` where there is no composition; `localWholeNumber` is
  the platform's whole-number format, the old `localVolume`). **Strings that
  name the unit come in pairs**: each kilo string has an `_lb` twin
  (`detail_set_line_lb`, `input_field_weight_lb`, `progress_e1rm_value_lb`,
  …; `workout_unit_lb`, `progress_lb`, `volume_lb`), picked with
  `byUnit(kg, lb)`, and `weightUnitSymbol()` is "kg" or "lb"; a new string
  with a unit in it needs its twin, in both languages. **The sheet works in
  the shown unit**: `weightSpec` takes the text and the ruler in it, steps
  and labels with `sheetWeight` (never `localWeight`, which would convert a
  second time), and the confirm turns the text into kilos with
  `parseWeightToKg`. **The charts work in the shown unit too**
  (`chartPoints(…, unit)`, the weekly bars, the sparklines), so the axes'
  ticks are round numbers of it; `metricNumber` writes a value already
  converted, `metricText(metric, kg)` converts first, and `chartSummary`
  takes converted values.
- **The ongoing notification** writes the Live Update chip in the unit
  (`OngoingWorkout.weightUnit`, from `ongoingWorkouts(weightUnit = …)`).
- **The watch** shows and steps in the phone's unit: the phone publishes it
  as `WatchWorkoutState.weightUnit` (additive, null for kilograms;
  `WatchStateSource(weightUnit = …)`), and a standalone watch stores it as
  its own (`followPhoneWeightUnit`, next to `followPhoneDefaultRest` in
  `TungWearApp`), since it has no screen for it; its own state carries that
  copy. `WatchApp` provides wear's `LocalWeightUnit` from the state;
  `AdjustScreen` works in the unit (`weightInUnit`, `weightScaleIn(unit)`,
  `AdjustField.step(…, unit)`) and `WatchApp` sends kilos, only for a
  change.
- **Voice** understands "pounds", "lbs", "lb" and "pund" in either app
  unit, and a weight said without a unit is in the app's
  (`parseUtterance(text, language, unit)`, see "Voice"); intents are always in
  kilos.
- **The web** has the same choice in Settings → Training (`WebPreferences.weightUnit`,
  localStorage `tung-weight-unit`, not synced). `App` rebuilds the screen when it
  changes; screens write weights through `container.weight(kg)`/`volume(kg)`/`unitSymbol`,
  the strings that name the unit take it as a parameter, the input sheet works in the
  shown unit and returns kilos through `parseWeightToKg`, charts convert before plotting,
  and voice passes the unit to `parseUtterance` and adds adjustments to a millionth.
- **Not in pounds:** the assistant, whose prompts and answers stay in
  `weight_kg` (`AiPrompt.kt`), which the app shows converted.
- **Tests:** core's `WeightUnitTest` and `VoiceGrammarPoundsTest`, data's
  `OngoingWorkoutTest` (the chip in pounds), and `WeightUnitFlowTest`
  (choosing pounds, a set typed in pounds stored in kilos and stepped by
  5 lb, an unchanged sheet keeping 82.5 kg).

