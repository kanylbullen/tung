## Traps

- **IPv6/Maven:** Gradle cannot reach Maven over IPv6 here.
  `gradle.properties` has `-Djava.net.preferIPv4Stack=true` both in
  `org.gradle.jvmargs` and as a `systemProp`. Do not remove them.
- **`local.properties`** with `sdk.dir=/home/xup/android/sdk` must exist and
  be gitignored. Without it AGP finds no SDK.
- **One gradle process at a time.** The machine is shared; never run parallel
  builds, and use `--no-daemon` so that no daemon is left behind. `/tmp` is
  tmpfs — put nothing large there.
- **`kotlinOptions {}` is gone.** The Android modules set their bytecode
  target in a top-level `kotlin { compilerOptions { jvmTarget } }` block
  (`data/`, multiplatform, inside `kotlin { androidTarget { compilerOptions } }`),
  the DSL Kotlin 2.2 keeps; the old block inside `android {}` is an error.
  KSP runs as KSP2 (the default since KSP 2.0): Room 2.6.x's generator
  crashed under it (`unexpected jvm signature V`), which is why Room is 2.8.
- **The wrapper is 8.11.1** and already downloaded. Do not run `gradle wrapper`
  with another version.
- **Strings only in resources.** No hard-coded strings in composables;
  everything goes in `res/values/strings.xml` (English, the default) and
  `res/values-sv/strings.xml` (Swedish), with the same names in both. The
  exercise names too — see "Exercise names are resources". A screen in `ui/`
  uses Compose Resources instead (`ui/src/commonMain/composeResources/values{,-sv}/strings.xml`,
  `stringResource(Res.string.…)` from `org.jetbrains.compose.resources`), with
  positional placeholders only (`%1$d`, never `%d`), no quotes around a text
  (Compose Resources shows them: Android's `", "` is `, ` there) and no
  escapes. **A string lives in one module**: `app/` code that needs one of
  ui's strings reads it from `Res` (both `stringResource`s can be imported
  side by side; overloads pick by type), and `ResourcesTest` fails on a name
  in both, a quoted or escaped ui string, or a missing Swedish name. Moving a
  screen: its strings go with it, and `app/` reads any it still uses from
  `Res`. Compose Resources pick the language from the process's
  default locale, not from the configuration: on a phone Android sets both
  from the app's language, and `FlowTest` does the same from the
  qualifiers' language (`defaultLocaleFromQualifiers`), so a `sv` flow test
  sees Swedish in `ui/` too (`SwedishFlowTest`, `AssistantFlowTest`).
- **The font is a Compose Resource** (`ui/src/commonMain/composeResources/font/archivo_variable.ttf`,
  read with `Res.font.archivo_variable` inside `ui/`; the APK carries it under
  `assets/composeResources/`). The OFL licence stays in app's `assets/licenses/`.
- No `!!`, no `GlobalScope`, no blocking DB calls on main. The DAOs are
  `suspend` or `Flow`.
- **A schema change without a migration crashes every installed phone** on
  open. Version + 1, the committed schema JSON, a `MigrationStep` in
  `DatabaseSchema.MIGRATIONS` and a `MigrationTest` case, always; see "Sync",
  "Schema".
