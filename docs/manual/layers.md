## Layers

Eight Gradle modules:

| Module | Kind | Depends on | Holds |
|---|---|---|---|
| `core/` | Kotlin Multiplatform (JVM, JS, iOS and watchOS klibs) | — | Domain rules, commands, sync and watch protocols |
| `data/` | Kotlin Multiplatform (Android, iOS and watchOS klibs) | `core` | Room, repositories, the CommandHandler, sync client, settings, rest timer, `TungContainer` |
| `data-fixtures/` | Android library (tests only) | `core`, `data` | The test doubles of data's seams: `FakeSyncServer`, `MemoryTokenStore`, `FakePushEnvironment`, `FakeHealthConnect` |
| `ui/` | Kotlin Multiplatform, Compose Multiplatform (Android, iOS klibs) | `core`, `data` | The screens every client shares, moved from `app/` a piece at a time, each in its old package: the theme (`ui/theme/`) and the Archivo font; the Routines tab and the routine page with their ViewModels, the routine row, the name and delete dialogs, and the programs list and one program with theirs (`ui/routines/`); the input sheet with its ruler and `repsSpec` (`ui/workout/`); the Exercises tab and picker, the exercise page and the equipment sheet with their ViewModels and the muscle map (`ui/exercises/`); Home (`ui/home/`); the active workout with its ViewModel, the rest sheet, the voice controls and `SpeechInput` (`ui/workout/`, `voice/`), whose platform is a `WorkoutPlatform` and whose timer a `RestTimerStore` (data's commonMain, `RestTimerController` on Android), the Progress tab, an exercise's progress, the sheet in a workout and the charts (`ui/progress/`, `ui/common/charts/`), the workout summary with its ViewModel (`ui/summary/`), the Assistant screen and the import's preview, review and summary with their ViewModels, `PayloadSheet` and `ConfidenceTag` (`ui/ai/`, `ui/importing/`, `ui/common/`), Settings' list and its groups with their ViewModels except Health Connect (`ui/settings/`, push through data's `PushControl`, Google sign-in as a `GoogleSignInResult` the platform supplies, `aiFailureText` in `ui/ai/`), and the discard dialog; History and a finished workout's page with their ViewModels (`ui/history/`) and `defaultRoutineName` (`ui/routines/`); the buttons, `RoutineName`, `WorkoutRow`, `Stat`/`StatRow`, `WorkoutReport`, the labels (`durationText`, `localDate`, `shortLocalDate`, `localWeekday`, `localWeight`) and the platform seams `exerciseDisplayName`, `weekdayName`, `localVolume`, `dateText`, `decimalSeparator` and `nameOrder` (`ui/common/`), with `muscleGroupLabel` and `equipmentLabel`. Strings are Compose Resources (`traps.md`, "Strings only in resources") |
| `app/` | Android app (phone) | `core`, `data` | The phone's screens, the phone side of the Data Layer |
| `wear/` | Android app (Wear OS) | `core`, `data` | The watch's screens, standalone and companion modes |
| `server/` | Ktor server | `core` | tung-server |
| `web/` | Kotlin/JS app (browser) | `core` | The web app: the log in the browser, its sync, the PWA shell |

Sections "Wear", "Server" and "Web" cover the last three, and "Apple Watch" the watch app in `iosApp/`.

### `core/` — domain logic without Android or the JVM

`core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/`, package
`io.github.kanylbullen.tung.core`. A Kotlin Multiplatform module
(`org.jetbrains.kotlin.multiplatform`), so that the phone, the watch, the
server, the web app and, later, an iOS app use the same code. Targets:
`jvm()` (bytecode 17 like the app), `js()` (the browser, for `web/`) and
the iOS app's `iosArm64()` and `iosSimulatorArm64()`, and the Apple Watch app's `watchosArm64()`, `watchosDeviceArm64()` and `watchosSimulatorArm64()`. The iOS klibs compile on Linux too
(`kotlin.native.enableKlibsCrossCompilation` in `gradle.properties`; the
Kotlin/Native compiler lands in `~/.konan`), so
`./gradlew :core:compileKotlinIosArm64` here, and CI, prove that
`commonMain` is iOS-clean before there is a Mac; linking a binary or running
a test on iOS needs one, which CI's `ios` job is (a `macos-15` runner,
free for a public repository; see "Building"). `src/jvmMain` holds the one thing that is
JVM-specific (`browseNameOrder`, the locale's `Collator`), `src/jsMain` the
browser's version of it (`Intl.Collator`, `BrowseJs.kt`). **The tests are
in `src/commonTest`** (kotlin.test) and run on every target: `:core:jvmTest`
(`:core:test` is an alias, so `./gradlew test` covers them), `:core:jsBrowserTest`
(headless Chrome, CI's `web` job; `src/jsTest` only loads kotlinx-datetime's
time-zone database, which the browser lacks) and `:core:iosSimulatorArm64Test`
(CI's `ios` job, on the Mac). That is the point: on 2026-11-03 a `\p{N}` in a
commonMain regex crashed the iPhone app, because Kotlin/Native's regex lacks it
and the tests ran only on the JVM. **`src/jvmTest` keeps only what needs the
JVM**, still on JUnit 4: files on disk (`CatalogTest`, the import tests over
`ImportTestFiles`, `AiMatchTest`, `AiWireFixturesTest`,
`HealthConnectSegmentsCatalogueTest`, `JefitRealExportTest`), the JDK as the
reference (`IdsJdkTest`, `Md5JdkTest`, `DiacriticsJdkTest`), a `Locale`'s
collator (`BrowseTest`), reflection (`CommandNamesTest`) and
`NoJvmImportsTest`. A new test goes in commonTest unless it needs one of
those. Two traps when moving one: kotlin.test takes the message **last**
(`assertEquals(expected, actual, message)`, `assertTrue(condition, message)`),
JUnit first; and Kotlin/Native rejects a comma in a backticked test name.
`runBlocking` is not common: a test over the in-memory stores, which never
really suspend, uses commonTest's `runNow`, and one that does suspend (`SyncLoopTest`)
`runTest`.

What belongs there: pure functions and plain data shapes that are calculated
the same on every client — volume, best set, records, pre-fill (`LoggedSet`,
`isLogged`), routine targets and start sets (`Routines.kt`), the program day suggestion (`Programs.kt`), weight/reps parsing and formatting, diacritic-insensitive search,
`MuscleGroup`/`Equipment`, the finer `Muscle` list and `MuscleIndex` (`Muscles.kt`), the id helpers (`Ids.kt`), the rest timer and the
current set (`RestTimer.kt`, `LogSet.kt`), and the catalogue models
with their JSON parsing (`CoreCatalog`/`CoreExercise` for `core.json`,
`ExtendedCatalog`/`ExtendedExercise` for `extended.json`, including the
extended-catalogue search), the command surface (`core/command/`, see
"Commands"), the picker's suggestions (`core/picker/`, see "Smart picker"),
the Exercises tab's browse list and the catalogue by id (`core/catalog/`),
the muscle map's shapes (`core/muscles/BodyMap.kt`) and a workout's sets per
muscle (`core/muscles/MuscleWork.kt`, see "Workout summary"), an exercise's history
(`ExerciseHistory.kt`; see "Exercises tab and exercise page"), progress
(`core/progress/`: estimated 1RM, sessions, weeks, streak, records; see
"Progress"), the sync protocol with its pure rules (`core/sync/`, see
"Sync"), and the import adapters (`core/importing/`, see "Import"). Core gets the catalogue as a `String`;
where the text comes from (APK assets, a file, the classpath) is the caller's
business. Room entities live in `data/` and map to core's shapes
(`SetEntry.toLogged()`); core never depends on Room.

**The rule: no `android.*`, `androidx.*`, `java.*` or `javax.*` imports in
`core/src/commonMain`, and no `Dispatchers.IO` (a caller passes its
dispatcher in).** Anything that needs a `Context`, resources or Room goes in
`data/`, Compose in the apps, and what needs the JVM in `core/src/jvmMain`;
if a function is mixed, split it and move the pure part. `NoJvmImportsTest`
(in `core/src/jvmTest`) scans `commonMain` and fails on such an import, and
the iOS compile catches what an import scan cannot: a JVM member reached
without one, such as `java.util.Map.merge` on a `MutableMap` (what
`Suggestions.kt` used until the targets came). Core's only
dependencies are `kotlinx-serialization-json`, `kotlinx-coroutines-core` and
`kotlinx-datetime` (0.7: the version Compose Multiplatform's material3
pulls into the iOS framework, so an older one leaves core's calls unlinked
there), all `api`. Dates and zones in core's API are
kotlinx-datetime's `LocalDate` and `TimeZone` (instants travel as epoch
millis; inside, `Instant` and `Clock` are `kotlin.time`'s, opted in per
file with `@file:OptIn(ExperimentalTime::class)` until Kotlin 2.3), and the apps convert at the edge (`toKotlinLocalDate()`,
`toKotlinTimeZone()`, `toJavaLocalDate()`). What the JVM used to supply is
pure Kotlin: the name-based ids (`nameBasedUuid` over `Md5.kt`, byte for byte
what `UUID.nameUUIDFromBytes` made, which `Md5JdkTest` checks against the JDK and `Md5Test` with the RFC's vectors everywhere),
diacritic folding and composition (`Diacritics.kt` over
`DiacriticTables.kt`, generated by `java core/tools/GenDiacritics.java` from
the JDK's Unicode tables, plus the Hangul syllables by their formula, so the
whole BMP folds as NFD minus the marks did and "벤치프레스" still matches
"베"; `DiacriticsJdkTest` compares with `java.text.Normalizer` over the whole
plane, `DiacriticsTest` checks written-out values on every target. Outside the BMP nothing folds: a surrogate pair is kept as typed), and
the server URL check (`checkServerUrl`, a small parser of
`scheme://host[:port][/path]`: a bracketed host must be a well-formed IPv6
literal, and a dotted name with a leading-zero octet, `010.0.0.5`, is a host
name that needs https, not a private address).

### `data/` — the shared data layer

A Kotlin Multiplatform module (`com.android.library` + `kotlin.multiplatform`:
`androidTarget()`, namespace `io.github.kanylbullen.tung.data`, minSdk 26,
and the iOS app's `iosArm64()`/`iosSimulatorArm64()`) with everything below
the screens, so the phone, the watch and later the iPhone run the same code
on their own databases. **`src/commonMain`** holds what every client runs the
same way: the Room entities, DAOs and `TungDatabase` (Room 2.8's
multiplatform API), the repositories, `RoomCommandTx`, the command handler and
resolver, the catalogue indexes, sync (`SyncClient`, `SyncStore`,
`SyncAccount`, `SyncSettings`), the assistant's client and service, the import
and the settings in DataStore (`datastore-preferences-core`). **`src/androidMain`**
holds what needs Android: `TungContainer`, the database builders,
WorkManager's `SyncWorker`, `EncryptedTokenStore`, the rest timer's alarm and
alerts, the ongoing notification, push, Health Connect, the Wear state and
`ExerciseNames`. **`src/appleMain`** (shared by the iPhone and the Apple Watch; `iosMain` holds only the two calls that differ, `watchosMain` those and the watch app's `watch/TungWatch`, see "Apple Watch") holds the iOS actuals (below) and the
iPhone's own parts: `KeychainTokenStore` (the session token and the AI key,
after first unlock, this device only; the Keychain outlives an uninstall, so
`IosContainer` forgets both on a fresh install, one with no `tung.db` yet:
`forgetKeychainOnFreshInstall`, issue #238), `IosRestTimer` (over common
`StoredRestTimer`, which the phone's `RestTimerController` shares, with a local
notification for "Rest over"), `IosSyncScheduler` (sync while the app runs),
`IosPush` (the APNs device token registered as an `apns` endpoint while
signed in, forgotten at sign-out) and `iosAppDirectory`/`iosSettingsDataStore`
(Application Support). Background sync is the Xcode app's `AppDelegate`
(`TungApp.swift`): the server's silent push and a `BGAppRefreshTask` call ui's
`IosApp.kt` (`onApnsToken`, `syncInBackground`), which also holds the one
`appContainer`, so a push that starts the app with no screen finds it.
The iPhone's container is `IosContainer` here in `appleMain` (the Apple Watch builds it too, see "Apple Watch"), beside
`TungContainer`'s layer; what lives in the app bundle comes in as functions
(the catalogue files, which ui ships as iOS-only Compose Resources copied
from `catalog/` by its `iosCatalogResources` task, and the "Rest over" text),
and `iosAppLanguage()` is the one answer to which language the app speaks.
ui's `MainViewController` builds it and shows `TungNavRoot` over it and
`IosPlatform`, with the catalogue's names for every screen
(`LocalCatalogueName`, read by iOS's `exerciseDisplayName`). Workouts it starts are
`phone`'s, so no server change is needed. A Keychain call from a Kotlin test
process on the simulator answers `errSecNotAvailable` (no app, no keychain),
so the Keychain is checked in the app, not in `appleTest`. The
platform seams, each one file per platform: `TungDatabase.build`, an
extension on the companion per platform (Room's Android open helper on the
phone and the watch; `BundledSQLiteDriver` over a file path on iOS), and the
`expect`/`actual` declarations `TungDatabaseConstructor` (Room generates the
actuals), `ALL_MIGRATIONS` and the seed callback (both running the SQL of
common `DatabaseSchema`), `RoomDatabase.transaction` (Room's `withTransaction`
on Android; on iOS a writer connection's `immediateTransaction`, which checks
the caller's `Job` before it commits, so a cancelled caller rolls back there
too: every rule that writes more than one row runs in one), `ioDispatcher`
(the platform's `Dispatchers.IO`, which common code cannot name), and
`syncHttpClient` and `aiHttpClient` (OkHttp on Android; Darwin on iOS, whose
engine has no connect timeout, only the socket one). The iOS klibs compile on
Linux and in CI (`:data:compileKotlinIosArm64`), so a JVM-only type in
`commonMain` fails the build before there is a Mac. The packages are the ones
the files had in `app/`:

| Package (`data/src/commonMain/kotlin/io/github/kanylbullen/tung/…`, Android-only parts in `androidMain`) | Contents |
|---|---|
| `data/` | Entities (`Exercise`, `Workout`, `WorkoutExercise`, `SetEntry`, `Routine`, `RoutineExercise`, `Program`, `ProgramDay`), `ExerciseDao`, `WorkoutDao`, `RoutineDao`, `ProgramDao`, `TungDatabase` (seeds the core catalogue's 70 exercises in `onCreate`), `ExerciseRepository`, `WorkoutRepository`, `RoutineRepository`, `ProgramRepository`, `ExtendedCatalogAssets.kt` (`ExtendedCatalog.fromAssets(context)`), `CatalogueMuscles` (core's `MuscleIndex` over both catalogue assets, `container.catalogueMuscles`), `CatalogueDetails` (core's `CatalogueIndex` the same way, `container.catalogueDetails`, for the exercise page), `EquipmentSettings` ("My equipment" in DataStore), `ProgressSettings` (the compact trends' metric and span), `AppCommandHandler` and `AppExerciseResolver` (see "Commands"), `TungContainer` and `TungHost`. `SeedExercises.kt` is generated. |
| `sync/` | Sync with tung-server: `SyncClient` (Ktor; also link codes, `/auth/methods`, Google login, `/me`), `SyncStore` (Room side), `SyncAccount` (sign in/out, link codes, triggers), `SyncWorker` + `WorkManagerSyncScheduler`, `SyncSettings` (DataStore), `TokenStore`/`EncryptedTokenStore`, `SyncMapping.kt`. See "Sync".  iOS: `KeychainTokenStore`, `IosSyncScheduler` (sync while the app runs).|
| `timer/` | `RestTimerStore` and common `StoredRestTimer` (the timer kept in the `settings` DataStore); Android: `RestTimerController` (stored timer + alarm), `RestAlarm`, `RestTimerReceiver` (declared in data's manifest), `RestAlerts` (vibration + notification); iOS: `IosRestTimer` (stored timer + a local notification). |
| `wear/` | `WatchStateSource`: the `WatchWorkoutState` of this device's database, with `WearSelection`/`WearSelectionHolder`. The phone publishes it to a companion watch; a standalone watch shows its own. |
| `ongoing/` | The ongoing notification of a workout in progress: `OngoingWorkout` (+ `ongoingWorkouts`, its Flow over the repositories, and `chipText`, the Live Update chip's text), `OngoingWorkoutNotifier`, `OngoingWorkoutReceiver` (its Log set and Add set). See "Ongoing workout and push". |
| `push/` | Push: `PushControl` and `PushStatus` (common), `PushRegistrar`, `PushEnvironment`/`AndroidPushEnvironment`, `TungFirebaseMessagingService`, `TungUnifiedPushReceiver`; iOS: `IosPush` (APNs). See "Ongoing workout and push". |
| `importing/` | Import from other apps: `Importer` (the one bulk write), `ImportService` (`container.imports`), `ImportHistory`. See "Import". |
| `ui/common/` | `ExerciseNames` and `Exercise.displayName(context)`; the composable `exerciseDisplayName` stays in `app/`. |

`../catalog` (`core.json`, `extended.json`) is an asset directory of the
library, so both APKs get it from there. The library's own strings are only
what library code shows (the "Rest over" and "Workout in progress" notifications), in
`data/src/androidMain/res/values{,-sv}/`; screens' strings stay in each app.

- **`app` and `wear` never touch Room.** No DAO, no `TungDatabase`, no
  `transaction` outside `data/`: the apps read the repositories' Flows
  and change data through `container.commands` (see "Commands").
- **`TungContainer(context, clock, createDatabase, createTokenStore, startedBy, createPushEnvironment, createHealthConnect, createAiKeyStore)`** is the
  one container. The application implements `TungHost` (`container`,
  `isInForeground`, the notification icon, the intents "Rest over" and the
  ongoing notification open), which
  is how `SyncWorker` finds the container and `RestAlerts` knows what to show,
  without the library knowing either app.
- **Tests:** `DirtyTrackingTest`, `SeedExercisesTest`,
  `RoutineEditingCommandsTest` (`create_routine` and the routine-editing
  commands through `AppCommandHandler`), `DeleteRoutinesCommandTest`, `AddExerciseCommandsTest`
  (`add_exercise` set counts and pre-fill, `add_set` with a count), `LogSetCommandsTest`
  (`log_set` only ticks; `add_next` and routine targets), `ProgressSetsTest` (the progress reads), `ImporterTest` and `SyncMappingImportTest` (see "Import"), `SyncClientTest` and `LinkClientTest` in `data/src/androidUnitTest` (Robolectric with the default
  application). `FakeSyncServer`, `MemoryTokenStore`, `FakePushEnvironment`
  and `FakeHealthConnect` are the module **`data-fixtures/`** (a plain Android
  library, `testImplementation(project(":data-fixtures"))` in data's own
  tests and in both apps): a multiplatform Android target has no test
  fixtures of its own.

### `app/` — the phone app

| Directory | Contents |
|---|---|
| `ui/` | `TungAppRoot` (the shared `TungNavRoot` over the container) and `AndroidPlatform` (ui's `AppPlatform` for the phone: BuildConfig, `displayName`, toasts, `BackHandler`, the workout's `WorkoutPlatform`, Credential Manager, `ACTION_OPEN_DOCUMENT` and the photo picker, Health Connect). Every screen, its ViewModel and its route are in the `ui/` module. |
| `ui/ai/` | The `ui/` module's Assistant screen (in-app AI with the user's own key), reached from the last row on Home; its settings are `ui/settings/AiSection.kt` in `ui/`. See "In-app AI (BYOK)". |
| `auth/` | `GoogleSignIn` and `AndroidGoogleSignIn` (Credential Manager), made by `TungApp.createGoogleSignIn()`. See "Sync", "Account". |
| `voice/` | `AndroidSpeechInput` (the phone's `SpeechRecognizer`) behind ui's `SpeechInput`, made by `TungApp.createSpeechInput()`; the workout's mic, hands-free mode and the mapping of intents are in the `ui/` module's `ui/workout/Voice*.kt`. See "Voice". |
| `ui/common/` | Formatting, shared components, `WorkoutReport`, `exerciseDisplayName` (displayed exercise names, over data's `ExerciseNames`), `Containers.kt`; the Canvas charts are in the `ui/` module's `charts/` (see "Progress"). |
| `ui/theme/` | In the `ui/` module now (`ui/src/commonMain/.../ui/theme/`, same package): colour tokens, typography, theme. The font families are composable (`archivoFamily()`, `archivoWideFamily()`), since Compose Resources loads the font; `TungTheme` builds the typography and number styles from them. |
| `wear/` | The phone's side of the Data Layer for a companion watch (section "Wear"). |
| `../catalog/` | The exercise catalogue as open data (CC0): `core.json`, `extended.json`, generator and import scripts. Shipped as an asset directory of `data/`. See `catalog/README.md`. |

The app's most important query is `WorkoutDao.previousSessionSets` — the sets
for an exercise from the latest finished workout that contains it. It drives
both "Last: 80 × 8" and the pre-fill of new sets.

