### Smart picker

Opened from a workout that already has exercises, with the search empty, the
picker shows **Suggested** first: up to six rows, each with a muted reason
("Often after Barbell curl", "Pairs with biceps", "Not trained yet today",
"Often together"), then the usual grouped list. Typing hides the section;
a tap is the same `AddExercise` as a list row. The ranking is pure and lives
in core, `core/picker/Suggestions.kt` (`suggest`), so a server or the watch
can rank the same way; the app only feeds it (`ExercisesViewModel`). Two
layers, with A the last exercise in the workout:

- **Learned**, from the latest 60 finished workouts
  (`WorkoutRepository.recentHistory`, `WorkoutDao.recentExerciseOrder`):
  B right after A weighs 3, B in a workout with any exercise of this one
  weighs 1, each times a recency factor from 1.0 (newest) down to 0.5 (60th).
- **Heuristic**, always added at half weight, from the catalogue's muscles
  (`container.catalogueMuscles`): +2 when B's first primary muscle
  complements A's (biceps–triceps, chest–lats/upper back, quads–hamstrings,
  front–rear delts, abs–lower back), +1 for a group not in the workout yet,
  −2 for A's own main muscle, −1 for abs and obliques unless nothing else is
  left. Exercises already in the workout are never suggested.

The candidates are narrowed to "My equipment" first (see "Exercises tab and
exercise page"); the workout's own exercises stay in the list given to
`suggest`, which reads their groups and never proposes them.

**Hand-over:** once A has three observations (recent workouts with A and
another exercise) the learned score is tripled, so the user's habits win;
before that the heuristic separates what history does not. Each row's reason
is the largest contribution; order is score, then name. **The learning is
derived from history every time the picker opens and is never stored or
synced**: no table, no column, nothing new in Private mode or on the server.
The server has no `suggest_exercises` MCP tool yet.

### Exercises tab and exercise page

**The tab** (`ExercisesScreen` without a picker target) lists the whole
catalogue: the user's exercises from Room (the core seed, custom ones and
extended entries already picked) and every extended entry that has no row
yet, by its English name. A row of chips under the search filters by
`MuscleGroup` ("All", then each group that has exercises; tapping the chip
that is on goes back to "All"); the search filters both, on the displayed
name, as in the picker. The list is in sections by `MuscleGroup` order,
sorted by name with the language's collation (`nameOrder`: `Collator` on Android, Foundation on iOS), then by ref, so equal names keep
their place. The merging, grouping, sorting and filtering are pure and live in
core (`core/catalog/Browse.kt`: `browseItems`, `browseGroups`, `browse`); the
ViewModel only feeds them, recomputing the rows when Room, the catalogue or
the language changes and the sections per keystroke. About 680 rows: always a
`LazyColumn` with stable keys (`b-<ref>`). A row opens the exercise page; the
picker keeps its behaviour (Suggested, "More exercises", add on tap).

**My equipment** (issue #65). Under the group chips (in the picker, under the
search) one chip, "Equipment: All" or "Equipment: 3", opens `EquipmentSheet`
(`ui/exercises/EquipmentSheet.kt`): "Everything" and "Bodyweight only", then a
checkbox per `Equipment`; every tap is saved at once and the last ticked box
cannot be unticked. Settings → Training has the same sheet behind its "My equipment"
row (`ui/settings/EquipmentSection.kt`). The set lives in the `settings`
DataStore (`data/EquipmentSettings`, key `my_equipment`, `container.equipmentSettings`),
**not synced**; unset (and choosing everything) means all, so a value added
later is included for a user who never narrowed it. The filter is pure in
core (`core/catalog/EquipmentFilter.kt`: `passes`, `filterByEquipment` with
an allow-list, and `browse`/`browseGroups` take `available`): the tab, the
picker's list, "More exercises" and Suggested apply it; bodyweight is a value
like the others, so unticking it hides bodyweight exercises. **An exercise
already in the workout or routine always shows** in the picker (the
ViewModel passes their ids as the allow-list; Suggested still never proposes
them). The import's chooser (`PickerTarget.Choose`) is not narrowed: it maps
history done with whatever there was. `EquipmentFlowTest` covers the tab, the
picker and Settings.

**The exercise page** (`ui/exercises/ExerciseDetail*`, route
`exercise/{ref}`). The ref is `core.catalog.ExercisePageRef`: a Room id, or
`ext:<free-exercise-db id>` for an extended entry with no row (URL-encoded in
the route). An extended entry picked since is found by its row
(`extendedExerciseId`), whichever ref opened it. The page shows the name,
equipment and group, the muscle map, two actions, the history when the
exercise has a Room row, and the instructions (numbered, muted). What the
catalogue says comes from core's `CatalogueIndex` (both files by exercise id)
through `container.catalogueDetails`; nothing of it is in Room.

- **Add to routine** opens a sheet of the user's routines, most recently used
  first (none: a hint to save a workout as a routine), and a tap runs
  `Command.AddRoutineExercise(routineId, ref)` with the defaults (3 sets, no
  target reps), then a snackbar "Added to Push day".
- **Add to workout** shows only while a workout is in progress and runs
  `Command.AddExercise(workoutId, ref)`, then opens the workout.
- An extended entry is named `ExerciseRef.Extended(id)` until it has a row,
  so the handler's get-or-create makes it; after that the page shows its
  (empty) history.
- **History**: `WorkoutDao.observeExerciseHistory` reads every counted set in
  finished workouts and core's `exerciseHistory` sums them: how many workouts,
  the best set (`bestSet`, weight × reps) and last session's sets (the first
  time the exercise appears in the latest workout, as `previousSessionSets`
  picks it). Under it, once there is history, **Progress** opens the
  exercise's progress (`progress/{exerciseId}`, see "Progress").

**The muscle map** (`MuscleMap(primary, secondary)` in `ui/exercises/`)
draws a front and a back body with Compose `Path`s: primary muscles in
`Tung.colors.accent`, secondary in the accent at 40 %, the rest a muted
surface tone, and one legend line "Primary / Secondary"; a screen reader gets
one node that names the muscles. The shapes are data in core
(`core/muscles/BodyMap.kt`): two outlines and, per `Muscle` and side,
normalised polygons hand-authored on a 100 × 200 grid (bilateral ones on the
left half and mirrored), simple and recognisable rather than anatomical. Some
muscles are on one side only (chest and abs on the front, glutes and lats on
the back). `BodyMapTest` checks that each of the 21 muscles has a region,
that every point is in 0..1 and inside its outline, and that the map is
symmetric. It is drawn at 160 dp high. No photos: free-exercise-db's images
have no documented origin.

### Progress

Issues #60 and #78. The last tab, after History, and two ways into one exercise's
progress. **All computation is pure in core**, `core/progress/` (package
`io.github.kanylbullen.tung.core.progress`, `ProgressTest`), so the tab, the
sheet and later the server and MCP compute the same:

- **`estimatedOneRepMax(weight, reps)`**: Epley, `w × (1 + reps / 30)`, only
  for 1–12 reps (`E1RM_MAX_REPS`); a single is the weight; null otherwise.
- **`ProgressSet`**: one set with its exercise, workout, workout exercise,
  the workout's start, positions and `completed`; **only logged sets count**
  (`isLogged`: ticked and reps > 0), and every function drops the rest
  whatever it is given.
- **`sessionPoints(sets, zone)`**: one `SessionPoint` per workout (an
  exercise added twice is one session), oldest first, with the date in the
  zone, the sets, the best estimate and its set, the top set (heaviest, ties
  to more reps) and the session volume; `value(ProgressMetric)` for `E1RM`,
  `TOP_SET`, `VOLUME` (null for `WEEKLY_VOLUME`, a week's number).
  `exerciseProgress(sets, zone)`: every exercise with a session, most
  recently trained first.
- **Ranges** (`ProgressRange`: `THREE_MONTHS`, `ONE_YEAR`, `ALL`) count back
  from today (`startOn`, inclusive; `within`).
- **Trends**: **`trendPoints(sessions, metric, range, today)`** is what every
  chart and sparkline plots, `TrendPoint(date, value)` oldest first: one per
  session in range that has a value, or for **`WEEKLY_VOLUME`** one per ISO
  week with a session, dated its Monday, the sum of its sessions' volume.
  Weeks without the exercise are no point (not zeros: x is the date, so a
  gap shows), and the range's first week counts whole, from the Monday of
  the week its first day falls in. **`change(points, metric)`** (and
  `List<TrendPoint>.change()`): first to last value, null with fewer than
  two. `TREND_RANGES` (3 and 12 months: `ONE_YEAR` is twelve months, called
  "1Y" on the exercise screen and "12M" in the compact trends),
  `TREND_METRICS` (`E1RM`, `VOLUME`, `WEEKLY_VOLUME`) and
  `ExerciseProgress.trend(metric, range, today)` (`RowTrend`: the latest
  value of all, the last session's or the last trained week's, then the
  values in range and their change) are what a tab row shows.
- **Weeks**: `weekStart` is the ISO week's Monday (1 January 2026 is in the
  week of 29 December 2025); `weeklyBuckets(sets, today, zone, weeks = 12)`
  has every week, empty ones as zeros, with the workouts that have a logged
  set in it and their volume. **`weeklyStreak`**: consecutive weeks with a
  workout back from this week; an empty *current* week does not break it
  (counting starts from last week), an empty earlier week does.
- **Records** (`exerciseRecords(sessions)`, `RecordKind` in rank order):
  heaviest weight, best estimated 1RM, most reps (of equal reps the heavier
  set), best session volume, each with its set, workout and date. A tie never
  takes a record: the first session to reach a value keeps it.
  `mostRepsAtOrAbove(weight, sets)`. **`beatsRecord(weight, reps, records)`**
  is the highest-ranked record a proposed set would beat: heavier than ever,
  else a better estimate, else more reps than ever at that weight or heavier;
  null with no reps, no history (nothing to beat, like `isNewRecord`) or when
  it only equals. Session volume is never answered for one set.
  `repsToBeatE1rm(weight, records)`: the fewest reps at that weight that beat
  the best estimate. `recentRecords` (`RECENT_RECORDS` = 5): standing records
  across exercises, newest first, leaving out an exercise's first session
  (it beat nothing) and keeping one per exercise and workout.
  `progressOverview` bundles weeks, streak, exercises and recent records.

**data**: `WorkoutDao.observeProgressSets()` (every exercise) and
`observeProgressSets(exerciseId)`: the counted sets of finished workouts with
exercise id and start, as `ProgressSetRow` (a query result in
`ProgressRows.kt`, not an entity: no schema change), one query per screen.
`WorkoutRepository.observeProgressSets` maps them to `ProgressSet`. Imported
workouts are ordinary finished workouts and count the same; the workout in
progress never counts.

**`ui/progress/`, in the `ui/` module** (`ProgressViewModel` and `ExerciseProgressViewModel`
compute on `Dispatchers.Default`; today and the zone are functions app's
`ProgressRoutes.kt` builds over `container.clock`; the dates go through
`skeletonDate`, `getBestDateTimePattern` on Android and
`dateFormatFromTemplate` on iOS):

- **The Progress tab** (`Routes.PROGRESS`, `ProgressScreen`, icon
  `ic_trending_up`): "Last 12 weeks" with workouts and weeks in a row, bars
  for workouts and volume per week; **Exercises**, most recently trained
  first, each row "Est. 1RM 112 kg · +14 kg in 3 months" (or "No change in
  3 months", or "1 session in 3 months" when the span holds fewer than two
  values), always with a sparkline of the span's values (one session is a
  dot, so the rows line up); **Recent records**. A row opens the
  exercise's progress. **The compact trends' choices** (issue #78), two
  rows of chips under the Exercises heading (`ChoiceChips`, the exercise
  screen's style; see below when they do not fit): the metric **Est. 1RM ·
  Volume · Weekly volume** (Volume is per session: "Session volume 480 kg ·
  +60 kg in 3 months"; "Weekly volume 930 kg · …" is the last trained
  week's) and the span **3M · 12M** ("−1 kg in 12 months"); default
  estimated 1RM over 3 months. Both are remembered in the `settings` DataStore
  (`data/ProgressSettings`, keys `progress_rows_metric`, `"session_volume"`
  or `"weekly_volume"`, and `progress_rows_range`, `"12m"`; the default is no
  key; `container.progressSettings`), **not synced**, and **shared with the
  sheet in a workout**: a choice in either is the other's. The weekly bars
  stay at 12 weeks whatever the choice.
- **Exercise progress** (`progress/{exerciseId}`, `ExerciseProgressScreen`):
  metric chips (Est. 1RM · Top set · Volume · Weekly volume, a menu on a
  phone since four do not fit) above a line chart, range chips (3M · 1Y ·
  All) below it, the records with dates, the last five sessions' sets. Reached from the tab and from the exercise
  page's **Progress**. Its choices start at estimated 1RM over 3 months each
  time and are not the compact trends'. Estimates and volumes are written in
  whole kilos, a top set as lifted.
- **The sheet in a workout** (`ProgressSheet`): each exercise header in the
  active workout has a trend button ("Progress for Bench press") next to its
  menu. The sheet shows the record line for the exercise's current set (the
  screen's current set if it is this exercise's, else its first open set):
  "96 × 7 would be a new best estimated 1RM", "… would be your heaviest
  weight", "… your most reps at 96 kg or more", else the reps at that weight
  that would beat the estimate, else "is no new record" (only a set that
  beats a record is in the accent; the rest is muted); then a compact
  chart between the tab's two chip rows (Est. 1RM · Volume · Weekly volume
  above, 3M · 12M below, the same remembered choice as the rows) and the
  last three sessions. It writes no training data; the open sheet is
  `rememberSaveable` state on the screen, and dismissing it leaves the list,
  its scroll and the selection as they were. Both screens use
  `ExerciseProgressViewModel`, keyed `progress-<exerciseId>` on the screen
  and `progress-sheet-<exerciseId>` in the sheet, which hands it
  `ProgressSettings` for its choices.
- **`ChoiceChips`** (`ProgressComponents.kt`) is always one line. It
  measures its chips (a `SubcomposeLayout` with a probe that is never
  placed and has no semantics) and, when they are wider than the line,
  shows instead one chip naming the choice with an arrow ("Show all
  choices") that opens a `DropdownMenu` of every option, the chosen one
  ticked. So it holds for any width, font scale and language; at the flow
  tests' 411 dp the exercise screen's metrics are the menu and every other
  choice is chips.

**Charts, `ui/common/charts/` (the `ui/` module)**, drawn with Compose `Canvas`, no chart
library: `LineChart` (line plus a dot per point, the last one larger, x
proportional to the date), `BarChart` (a zero is a short baseline mark), and
`Sparkline` (no axes). One accent (`Tung.colors.accent`) for the data,
`border` for grid lines, labels muted, 12sp, tabular; at most four y labels
(`niceTicks`: steps of 1, 2, 2.5, 5 × 10ⁿ, `NiceTicksTest`), the first and
last date under the x axis as the locale writes a short month and day
(`shortDate`, `getBestDateTimePattern("MMMd")`). **Each chart is one semantics
node whose content description is its summary** ("Estimated 1RM, 3 months:
from 98 to 112 kg", "Weekly volume, 12 months: from 360 to 930 kg";
`chartSummary`, a row's sparkline too), which is what a screen reader says and what
`ProgressFlowTest` asserts; with fewer than two sessions in range the chart is
"Log this exercise in two workouts to see a chart" and the summary says so.

### Workout summary

The screen after Finish (`ui/summary/` in the `ui/` module, route `summary/{id}`,
`SummaryScreen` + `SummaryViewModel`, which takes today and the zone as
functions; `TungNavRoot` builds it), one `LazyColumn` (`SUMMARY_LIST_TAG`)
under the top bar, with **Done** and what there is to save (see "Routines":
**Save as routine**, nothing, or **Update “Push day”** above **Save as new
routine**) in a bottom bar that stays put whatever is scrolled:

- **Stats**: duration, sets, volume, as before.
- **Exercises**: each row "2 sets · 960 kg · Est. 1RM 112 kg" (logged sets,
  `ExerciseReport.volumeKg`, `e1rmKg`: the best Epley estimate of its sets),
  "New record" when it is one, and the best set in large numbers.
- **Muscles worked**: the body (`MuscleHeatMap`, the exercise page's
  `BodyMap` with each muscle in the accent by how much it was worked, from
  30 % for the least to full for the most) and a row per muscle, most worked
  first: its name, its percentage and a bar against the most worked one.
  The numbers are core's **`muscleBreakdown`** (`core/muscles/MuscleWork.kt`,
  `MuscleWorkTest`): **sets per muscle**, so weight does not enter
  (bodyweight work counts, a heavy squat does not drown the curls). Each
  logged set credits each primary muscle of its exercise with one set and
  each secondary one with `SECONDARY_SET_CREDIT` = 0.5; a muscle in both is
  primary. Percentages are of all credit and rounded by largest remainder
  (`wholePercents`), so they add up to 100 (a sliver shows "<1%"). The
  muscles come from `container.catalogueMuscles`; a custom exercise has
  none, and its sets are a muted line ("2 sets of custom exercises are not
  counted…", `uncountedSets`). A screen reader hears the map as "Muscles
  worked: chest 50%, front delts 25%, triceps 25%".
- **Progress**: the compact trends' chips (Est. 1RM · Volume · Weekly
  volume, 3M · 12M; the same remembered choice as the Progress tab and the
  workout sheet, `ProgressSettings`) and, per exercise of the workout (once
  each, in workout order), its name, which opens its progress
  (`progress/{exerciseId}`), and a `ProgressChart` over every finished
  workout (`WorkoutRepository.observeProgressSets()`), this one the last
  point.

`SummaryFlowTest` (light and dark) covers the rows, the muscles and their
percentages, the charts and the shared choice.

