# Tung — agent manual

Strength training log for Android. Local first: everything lives in Room on
the phone and the app works fully without a network or an account. Sync with
an optional tung-server is opt-in, from Settings → Account. A web app
(`web/`, see "Web") runs the same `core` in the browser as a PWA.

## Language

English is the repository language: code, comments, documentation, commit
messages and pull requests. The app's default locale is English
(`res/values/`), and Swedish (`res/values-sv/`) is the first translation.

Adding an app language:

1. Copy `res/values/strings.xml` to `res/values-<lang>/strings.xml`, and
   the shared screens' `ui/src/commonMain/composeResources/values/strings.xml`
   to `values-<lang>/` beside it, and translate both. Keep exactly the same
   string names. `ai_language_tag` (in the `ui` file) is
   the new language's tag, and `aiLanguageName` in
   `core/.../core/ai/AiLanguage.kt` gets its English name, or the assistant
   keeps writing English (see "In-app AI (BYOK)").
2. Add `<locale android:name="<lang>" />` to `res/xml/locales_config.xml` and
   the tag to `resourceConfigurations` in `app/build.gradle.kts`.
3. Only if the catalogue gets that language: add `name.<lang>` to the entries
   in `catalog/core.json`.
4. Run `python3 -I catalog/tools/gen_android.py`. It manages the `ex_*` block
   in every `values-<lang>/strings.xml` that has the catalog markers; without
   `name.<lang>` the block stays empty and the exercise names fall back to
   English.

## Stack (decided)

Kotlin 2.2.21 (KSP 2.2.21-2.0.5, KSP2), Jetpack Compose (BOM 2026.05.01: Compose 1.11; lifecycle 2.9.2) and, for the shared screens in `ui/`, Compose Multiplatform 1.10.3 (the last line whose iOS klibs are compiled with Kotlin 2.2; on Android its artifacts are Jetpack Compose's and the BOM's 1.11 wins),
Material 3, Room 2.8.5 via KSP, Navigation Compose 2.9 (JetBrains' multiplatform `navigation-compose` 2.9.2 in `ui/`, androidx's on Android), ViewModel + StateFlow, coroutines, Preferences
DataStore 1.2.0 (small state outside Room; 1.2 is the first with watchOS klibs). AGP 8.9.1,
Gradle 8.11.1 (wrapper), build-tools 36.0.0 (pinned in the five Android
modules: AGP's default is not compileSdk's). compileSdk 36; targetSdk 36 on
the phone (Play's requirement since 2026-08-31) and 35 on the watch (Play's
Wear OS bar; Android 16's behaviour changes are not wanted there yet);
minSdk 26. For sync only:
Ktor client 3.0.3 (OkHttp engine, kotlinx JSON), WorkManager 2.10.0,
androidx.security-crypto 1.0.0 (the stable release) and lifecycle-process;
for Sign in with Google, Credential Manager (`androidx.credentials` 1.3.0
with its Play services provider) and `googleid` 1.1.1, in `app/` only.

**No Hilt/Koin.** `TungContainer` (in `data/`, built by `TungApp` and by the
watch's `TungWearApp`) holds the database and the repositories lazily, and
implements data's common `TungServices`: what the shared screens need (the
repositories, `commands`, the settings, sync, the assistant, the time). The
whole phone app is `TungNavRoot` in the `ui/` module (`ui/.../ui/TungNavRoot.kt`):
the bottom bar, every route, and each ViewModel built with `viewModel { ... }`
from `TungServices`, getting repositories (for reads), `commands` (for every
change, see "Commands") and nav arguments in the constructor; the active
workout's also passes `createSavedStateHandle()`, for the rest timer, and so
does the Routines tab's, for its selection. What only a platform knows comes
in through ui's `AppPlatform` (the build, exercise names, toasts, back, the
workout's speech and permissions, Google and Apple sign-in, the import and
photo pickers, the health store); the phone's is app's `AndroidPlatform`, and
app's `TungAppRoot` is one call: `TungNavRoot(container, AndroidPlatform(app))`.
Health Connect's screen still builds its ViewModel with app's `factoryOf`
(`ui/common/Containers.kt`).

