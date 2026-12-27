## Import

Issue #5; the design is `docs/architecture.md`, "Import from other apps".
Jefit is done; Strong and Hevy follow in the same frame.

- **core, `core/.../core/importing/`** (pure, tested). `splitSections` cuts a
  multi-section CSV export (`### NAME ####` … `######`) into tables **found by
  their header row**, never by line position (Jefit's ROUTINES holds three
  kinds of sub-table, each with its own header before every row); the same
  header right under data rows is a stray row and is dropped and counted.
  An `ImportAdapter` (`IMPORT_ADAPTERS`, `adapterFor(text)`) recognises its
  format and parses it into a plain `ImportBundle`: workouts (oldest first,
  finished, kg, sets logged only), routines, custom-exercise names,
  `skipped: Map<SkipReason, Int>`, `setTypes` (warm-up, drop, failure) and a
  `SetRowAccount`. Nothing in it is resolved yet.
- **`JefitImport`** (recognised by the WORKOUT SESSIONS and EXERCISE LOGS
  markers; the layout is documented in its KDoc). Set rows (EXERCISE SET
  LOGS) are **always lbs** and are converted and rounded to 0.5 kg; a log
  without set rows parses its `logs` text (`"15.0x8,25.0x8"`) **in the
  account's unit** (SETTING `mass`). A session with `starttime` 0 (Jefit has
  them) takes its logs' times; logs with `belongsession` 0 become one
  workout per `mydate` at noon, adopting a log-less session of that day if
  there is one. Each Jefit routine day with exercises becomes a Tung routine
  ("<package> · <day>", just the day when the package has one), exercises in
  `mysort` order, `setcount` → target sets, the most common `targetrep` →
  target reps; identical days once; programs are not imported.
- **Decisions** (taken for #5): warm-up, drop and failure sets are imported
  as ordinary logged sets (Tung has no set types) and the preview says how
  many; cardio (CARDIO LOGS, and exercise logs that CARDIO EXERCISE LOGS
  points at) is skipped and counted; 0-rep sets are skipped (they would not
  count as logged); PROFILE, EXERCISE RECORDS, FAVORITE EXERCISES and NOTES
  are not read.
- **Ids are deterministic:** `importId(source, kind, parts…)` =
  `nameBasedUuid("tung:import:<source>:<kind>:<parts>")`, with the
  Jefit user id and the rows' own ids as parts (workout: session id, or
  `date:<mydate>`; workout exercise: log id; set: log id and set index;
  routine: day id; routine exercise: day and row id). A custom exercise the
  review creates gets `importedCustomExerciseId(source, name)`. So a second
  import of the same, or a newer, export adds nothing.
- **Names.** `resolveImportNames`: the alias table
  `catalog/aliases/<source>.json` first (`{"source", "aliases": {name: key or
  "ext:<extended id>"}}`, compared with `normalizeExerciseName`, sorted by
  name), then core's exact-name rule (`ExerciseRef.ByName`), else
  `ImportMatch.Unmatched` for the review. **Only exact equivalents with the
  same kind of load go in the table** (a dumbbell or machine variant is not
  the barbell lift: its weights would poison "Last" and the pre-fill); the
  rest is the person's choice. `ImportResolutionTest` checks that every
  alias target exists. The tables ship as assets of `data/` like the
  catalogue.
- **Offline suggestions** (issue #71, `ImportSuggestions.kt`). An unmatched
  name carries up to five suggestions from `importSuggestions`: the load is
  read off the name (`inferEquipment`: dumbbell/db, barbell/bb, ez bar,
  kettlebell/kb, machine/smith/lever, cable, band, bodyweight/body weight;
  two different loads named, or none, is null), the other words are scored
  the way `matchExerciseName` scores them (`rankByName`), and among equal
  scores a candidate with the same equipment comes first
  (`ExerciseCandidate.equipment`, which the resolvers fill in). So "Dumbbell
  Deadlift" leads with Stiff-Legged Dumbbell Deadlift, not barbell
  `deadlift`; the words still beat the load (a dumbbell push press, which the
  catalogue lacks, leads with the barbell one). `nameUsage` counts per name
  the workouts it was logged in, its sets and the routines that list it.
- **Room** (version 3, `MIGRATION_2_3`): `Workout.importSource` (`jefit`)
  and `Workout.importBatchId` (one per import run, indexed), both nullable,
  synced as `import_source` and `import_batch_id` with the null-keeps rule
  (app `SyncMapping`, server `keepWhenNull`; server `V11__import_source.sql`,
  validated as a lower-case key and a UUID, shown by `WorkoutDto`, the export
  and MCP history, not taken by `PUT /workouts/{id}`).
- **data, `importing/`.** `Importer.apply(bundle, choices)` is **one Room
  transaction** with `IGNORE` on the deterministic ids: the chosen exercises
  (an extended entry gets its row, "Create" a custom one), every workout not
  here yet with its exercises and sets (ticked, stamped `updatedAt` now and
  dirty like every write), then the routines through
  `RoutineRepository.createFromPlan`, the `save_routine_plan` path, with the
  import's ids. A workout already here is left alone, so changed choices
  never half-update one. Tombstones of rows written again (a re-import after
  an undo) are removed, so sync brings them back. `undo` deletes the batch's
  workouts (`WorkoutRepository.deleteImportBatch`, the ordinary delete with
  tombstones) and the routines it created; custom exercises stay (there is no
  delete path for exercises). **This is the one bulk write outside
  `container.commands`**: no command expresses a whole history; a server
  import route (later) will call the same core adapter.
  `ImportService` (`container.imports`) reads (adapter, alias table from the
  assets, resolution, all on `Dispatchers.Default`), applies, undoes, and
  remembers the last import in the `settings` DataStore (`ImportHistory`).
- **app.** Settings → Data (`ui/settings/ImportSection.kt`, in `DataSettingsScreen`):
  "Import from Jefit" opens the system file picker (`ACTION_OPEN_DOCUMENT`,
  `text/*` and `*/*`), and "Undo last import" while one is remembered; it
  asks first ("Remove 138 imported workouts?", "Workouts you logged in Tung
  are kept."), since it deletes every workout the import added.
  **"Delete routines from the last import (N)"** (issue #79) shows while
  routines that import created (`LastImport.routineIds`) still exist, N
  counting those that do (live, over the routines Flow); it asks with
  `DeleteRoutinesDialog` ("The import's workouts are kept.", plus the program
  days that go) and runs one `DeleteRoutines` with those ids. The import's
  workouts are untouched, and undo still works afterwards: it deletes the
  batch's workouts and skips routines that are already gone. The
  file goes to `import?uri=…` (`ui/importing/`): read on IO (at most 64 MB),
  then the preview — date range, workouts · sets · routines, the set types
  imported as normal sets, what was skipped and why — and the review: each
  unmatched name has **Choose** (the picker with `PickerTarget.Choose`,
  which hands the exercise back through the import entry's saved state and
  adds nothing), **Create** (a custom exercise with the source's name) and
  **Skip**. Under each name: "In 12 workouts" or "Only in routines"
  (`ImportPreview.usage`), so the person sees which names carry history, and
  the best two offline suggestions as chips ("Lat pulldown?"); a chip is the
  same as Choose with that exercise. Above the rows, "Create all remaining"
  and "Skip all remaining" decide only the rows still "Not decided", and
  "8 of 11 decided" counts the rows (`ImportUiState.decidedCount`).
  **A decided row collapses** (issue #77, `DecidedRow`): the name, the usage
  line and one decision line in `accentText` with a check ("✓ Leverage Iso
  Row", "✓ Create “Heel Walking”", "✓ Skipped"), one node for a screen reader
  ("Machine Seated Row: imported as Leverage Iso Row"), and a quiet **Change**
  text button (described "Change Machine Seated Row"). No filled button, no
  chips, no proposal and no Choose/Create/Skip while it is collapsed: after
  Accept an accent-filled Choose read as the next step. Every decision path
  (Accept, a chip, Choose's pick, Create, Skip, the bulk actions) goes
  through the ViewModel's `choose` or the bulk functions and collapses the
  row the same way. **Change** (`reopen`) puts the name in
  `ImportUiState.reopened`: the row shows exactly the open layout again
  ("As …", the selected chip), but **the decision stands until a new one is
  made**, so the counter keeps it, Import stays enabled, and Choose then back
  from the picker leaves it decided; the next decision collapses it, and the
  bulk actions leave a reopened row alone (it is decided).
  Import is enabled once every name is decided; the summary says
  what was added and offers "Undo import".
- **"Suggest with the assistant"** (issue #71), above the rows when a BYOK
  provider is set up (`AiConfig.configured`): one `AiRequest.MatchExercises`
  on the tap, through `AiService.prepareMatch` and `send`, so "What is sent"
  comes first the first time and whenever "Show what is sent" is on (the
  Assistant's `PayloadSheet`). It sends the undecided names (all of them when
  every one is decided) with their offline top five, and the core catalogue;
  never history, routines, the account, the device or the server, and no
  custom exercise of the user's. While it runs the list says "Asking the
  assistant…"; a failure is one line with the Assistant's failure texts and
  the review works as before. Each row then shows "Assistant suggests: Lat
  pulldown" and its confidence tag, with **Accept** (Choose that exercise), or "Assistant: no
  good match", with the model's note; "Accept all high-confidence" decides the
  undecided rows whose proposal is high. **The confidence is a tag**
  (issue #75, `ui/common/ConfidenceTag.kt`) beside "Assistant suggests: Lat
  pulldown": high an accent-filled chip ("High", `accent` fill, `onAccent`
  text), medium an accent outline ("Medium", `accent` outline, `accentText`
  label), low a muted outline ("Low"); "no good match" is muted text with no
  tag. A screen reader hears "High confidence". **Accept** is the primary
  button on a high proposal and the secondary one on medium and low, and
  rests (disabled) once that exercise is the row's choice. **Nothing is applied without a
  tap**: a suggestion or a proposal never decides a row by itself.
- **History, not news.** Imported workouts count for History, "Last",
  the pre-fill and the picker's learning; `buildWorkoutReport` never marks one
  as a new record. Dates outside the current year show the year
  (`localDate`).
- **Tests.** Core: `ExportSectionsTest`, `JefitImportTest` and
  `ImportResolutionTest` against `core/src/jvmTest/resources/import/jefit/export-synthetic.csv`,
  a hand-written export in the real layout with made-up values (every quirk:
  sub-tables, lbs rows vs logs text, a log without rows, the 1970 session,
  loose logs, a stray header, warm-up and drop sets, cardio). **A real export
  is personal data and never goes in the repository**; `JefitRealExportTest`
  runs only with `TUNG_JEFIT_EXPORT=/path/to/export.csv` (`./gradlew :core:jvmTest
  --tests '*JefitRealExportTest' --rerun --no-daemon`) and prints the counts.
  `ImportSuggestionsTest` (the equipment words, the order, `nameUsage`, and
  the eleven names a real export left unmatched, printed with their top
  suggestions) and `AiMatchTest` (see "In-app AI (BYOK)").
  Data: `ImporterTest` (stamped and dirty, idempotent, undo with tombstones
  leaves other workouts, re-import after undo), `SyncMappingImportTest`,
  `DeleteRoutinesCommandTest` (`delete_routines`: one transaction, tombstones
  for routines, their exercises and program days, history kept, gone ids),
  `MigrationTest`, and `AiServiceTest`'s matching case. Server:
  `ImportColumnsTest`. Flows: `ImportFlowTest` (the picker answered through
  Robolectric's `receiveResult`, no app seam; "Delete routines from the last
  import" and undo after it; a suggestion chip and "Skip all
  remaining"; the assistant against a MockWebServer, "What is sent", the
  proposals and "Accept all high-confidence"; the confidence tags and
  Accept's style in the light and the dark theme; Accept collapsing a row,
  Change reopening it with the decision kept, the counter, and "Create all
  remaining" collapsing the rest). `AssistantFlowTest`
  checks that an `en-rSE` phone asks for English and an `sv` one for
  Swedish; core's `AiLanguageTest` the mapping and every request type.

