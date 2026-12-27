## Web

`web/` is the web app (the path was decided 2026-10-30, recorded in
`docs/architecture.md`, "Open decisions"): Kotlin/JS in the browser,
installable as a PWA and working without a network, over the same `core` as
everything else. Package `io.github.kanylbullen.tung.web`, UI in Compose
HTML (DOM elements as composables with the Compose runtime; the
`org.jetbrains.compose.runtime:runtime` and `org.jetbrains.compose.html:html-core`
libraries, no `org.jetbrains.compose` plugin). Build and layout:
`web/README.md`. What runs today: sign in, sync, Home with Today, the
workout, its summary, History, Routines, programs, Exercises with each
exercise's page, Progress, Settings and the Jefit import (`importing/`:
core's adapter in the browser, `WebImporter` the one bulk write as on the
phone, the last import in localStorage) and the Assistant (`ai/`: core
builds and reads every request, the key and settings in localStorage,
Anthropic asked for `anthropic-dangerous-direct-browser-access`), and voice
(`voice/`: the browser's `SpeechRecognition` where there is one, core's
grammar, the phone's `voiceAction` rules; no hands-free mode yet).

- **The log lives in memory and is persisted to IndexedDB**
  (`store/TungStore.kt`, `store/IndexedDb.kt`). The eight tables hold the
  **wire rows themselves** (`SyncExercise`, `SyncSet`, …, core's protocol
  types) with a dirty flag, so there are no entity classes of their own and
  nothing to map at sync; a tombstone is a (table, id, deletedAt, dirty).
  At start everything is read once (`IndexedDbStore.loadInto`); every
  change goes to memory first and appends `Write`s to a journal that is
  written in **one IndexedDB transaction issued whole** (`write`). The
  reason: an IndexedDB transaction closes as soon as control returns to the
  event loop with no request pending, and a coroutine resumed through
  Kotlin/JS's dispatcher does exactly that, so a rule that read IndexedDB
  row by row between suspensions would lose its transaction. `version`
  ticks after each batch (`bump`) and a screen recomputes what it shows
  (`remember(version)`). The catalogue's seventy are seeded at start from
  `catalog/core.json` (shipped as a resource) with the phone's ids and
  `updatedAt` 0, not dirty (`seedCatalogue`).
- **Sync is the phone's** (`sync/WebSync.kt`): core's `SyncLoop` (below,
  "Sync"), the same object the phone and the watch run, over the browser's
  store, `WebSettings` and `fetch`. `TungStore.apply` is `SyncStore.apply`
  over memory: parents first, a row completed from the local one when the
  wire row leaves a required field null (`TableSpecs`, the phone's
  `SyncMapping`), the null-keeps fields (`started_by`, Health Connect, the
  import), a parent that is missing skips the row, an exercise in use is
  not deleted, a deleted parent takes its children (Room's cascades, by
  hand), and the dirty flags of a request's rows are cleared only with the
  `updatedAt` they went with.
  **The server must list `X-Tung-Device` in its CORS headers** (it does
  since this module: `Application.kt`, `allowHeader(DEVICE_HEADER)`); against
  an older server the browser's preflight is refused and every sync reads
  "could not reach the server" while sign-in works, which the phone never
  sees because it sends no preflight. Deploy the server before the web.
  Triggers: app start when signed in, after sign-in, "Sync now", the
  `online` event, the page becoming visible, and every
  `WEB_SYNC_INTERVAL_MILLIS` (5 min) while the page is shown and signed in
  (`PeriodicSync`; a page gets no push, so it asks more often than the
  phone's 15 min, and never while hidden). One
  request may take `REQUEST_TIMEOUT_MILLIS` (120 s, the phone's), then it
  is aborted and counts as unreachable (`Http.kt`).
- **Account** (`sync/WebAuth.kt`, `sync/WebSettings.kt`): email and
  password against `/api/v1/auth/login`, or **Create account** against
  `/register` with the app's language for the welcome email (409 and
  `weak_password` named as on the phone), the default server
  `DEFAULT_SERVER_URL` in `WebContainer.kt` (the phone's
  `BuildConfig.DEFAULT_SERVER_URL`), `checkServerUrl` as the gate. The
  server, email, token, cursor, last result and device id (`X-Tung-Device`)
  are strings in IndexedDB's `meta` store. **The token is in IndexedDB like
  everything else**: a browser has no Keystore, and any script of the
  origin could read it wherever it was. Signing out forgets the token here
  and on the server, **and the assistant's API key in localStorage**
  (`WebAiSettings.removeKey`, also on account deletion: the next person at
  the browser must not spend it; Settings says so under Sign out), and
  keeps the log in the browser, as the phone does. Sign in marks
  everything dirty except the untouched catalogue rows (`nameKey` set and
  `updatedAt` 0), as `SyncDao.markExercisesDirty` does, unless the log is
  another account's (issue #152): `sync/WebSignIn.kt` is the phone's rule
  (core's `localDataOnSignIn`, the owner in `meta` as `owner_server_url`
  and `owner_user_id`, `WebSettings.owner`), the sign-in screen asks the
  phone's question (`OtherAccountDialog`: both buttons secondary, the
  focus on Add, the unsynced count from `TungStore.unsyncedCount`),
  "Delete them" is `TungStore.wipe` (no tombstones, the catalogue back to
  the seed, one IndexedDB transaction), and dismissing it, or the page's
  `pagehide`, revokes the held token (best effort).
  `WebSignInTest`. Settings has the phone's "Change password…" (shown when
  `/me` says `has_password`, `WebAdmin.account`, the one `/me` read Settings makes as it
  opens) and "Sign out other devices…" (`WebContainer.changePassword`,
  `signOutOthers`, both with the browser's `X-Tung-Device`; only a 401 signs
  out), each with its dialog. `WebAuthSessionsTest`.
- **Home and History** (`ui/HomeScreen.kt`, `home/HomeModel.kt`,
  `ui/HistoryScreen.kt`): a bottom bar switches them by the location's
  hash (`#/`, `#/history`), so back and forward work and a link opens a
  tab. Home is the phone's: "Last 7 days" from core's `thisWeek` over
  `progressSets(store)` (the hero number, workouts and sets or the 7 days before,
  "Best of the last 12 weeks", the seven days as bars), the workout in
  progress (read-only until the web has a workout screen), the three most
  recently used routines and the three latest workouts. The seven days are the
  browser's local days: kotlinx-datetime needs a time-zone database in
  the browser, `@js-joda/timezone`'s ten-year range, loaded in `Main.kt`.
  `HomeModelTest`.
- **Commands** (`store/WebCommandStore.kt`): every change to training data
  is core's `CommandExecutor` (`container.commands`, `startedBy = web`) over
  `WebCommandStore`, the browser's `CommandStore`: one command at a time
  over `TungStore`, every write stamped `updatedAt` and dirty and every
  delete a dirty tombstone (`WebCommandTx`, as `RoomCommandTx`), then the
  command's journal in one IndexedDB transaction. A result that is not
  `Done`, or a throw, is undone in memory from the transaction's inverse
  log and writes nothing, as the server's store rolls back. A `Done` asks
  for a sync. The resolver (`WebExerciseResolver`) is the store's exercises
  with the core catalogue's names in every language and the extended
  catalogue's entries not picked yet, so a command naming one makes its
  row. Both catalogue files are shipped and precached
  (`container.catalogue`, `WebCatalogue`: the muscles and the exercise
  pages), `extended.json` read after the log is on screen. **`started_by = "web"` needs a server that knows it**
  (`StartedBy.WEB`, `SyncValidation`): an older one refuses the sync with a
  4xx until it is redeployed. `WebCommandsTest`.
- **A workout logged after the fact** (`ui/WorkoutTimeDialog.kt`), as on
  the phone: History's "Log past workout" with `<input type="date">` (not
  after today) and `<input type="time">`, remembered as past in
  localStorage (`PastWorkoutStore`, `tung-past-workout`); the workout
  screen's start in place of the clock, no rest timer for such a workout,
  Finish with a duration (`finishDurationPreset`, −/+ 15 min), and "Change
  date and time" on a finished workout's page (`set_workout_time`, a refusal
  shown in the dialog).
- **Strings** are Kotlin (`i18n/Strings.kt`: `English`, `Swedish`,
  `stringsFor(navigator.language)`), the phone's wording where the screen is
  the same; a new language is a new object. Exercise names come from the
  catalogue's `name.<lang>` in `core.json` (`exerciseDisplayName`), so the
  `ex_*` resources are not generated for the web. Dates and numbers are the
  browser's `Intl` (`ui/Format.kt`).
- **PWA** (`src/jsMain/resources/`): `index.html` loads `tung.js` (the
  webpack output name) and `styles.css` (the colour tokens as CSS
  variables, dark and light by `prefers-color-scheme`, Archivo from the
  phone's `archivo_variable.ttf` cut to Latin as `fonts/archivo_latin.woff2`,
  116 kB, both axes kept, made with fontTools as `web/README.md` says, and
  shared with the landing page; its OFL is copied at build);
  `manifest.webmanifest` (relative `start_url`, so a subpath works) and
  the icons (the launcher's plate as PNG, generated once with Pillow);
  `sw.js` precaches the shell and serves it cache-first, never touching
  another origin or anything but GET, and its cache name carries
  `@buildId@` (the commit and the build time, replaced by
  `jsProcessResources`), so a new build drops the old cache. The
  catalogue, the typeface and the licence are copied into the site from the
  repository's one copy of each by the build, never duplicated in `web/`.
- **Versions.** Compose Multiplatform **1.10.x is the last line built with
  Kotlin 2.2** (1.11 needs 2.3); raise it with Kotlin. Kotlin/JS downloads
  Node.js and Yarn into `~/.gradle` and pins npm packages in the root's
  `kotlin-js-store/yarn.lock`, which is committed.
- **Tests** (`web/src/jsTest`, Karma in headless Chrome, `:web:jsBrowserTest`):
  `TungStoreTest` (the merge rules), `HistoryRowsTest`, `IndexedDbStoreTest`
  (the real IndexedDB: written, reopened, read back), `WebSyncTest` (the
  loop and sign-in against a scripted transport: `WebSync` and `WebAuth`
  take a `PostJson`, `fetch` by default) and `StringsTest` (the tag mapping
  and the browser's formats). No screen test yet.
- **Not there yet:** the workout screen (logging sets), every other screen, a
  second tab (two tabs each hold the log in memory; the last write per row
  wins at the next load), Sign in with Google.
- **Hosting**: tung-server serves it. The Docker image builds
  `:web:jsBrowserDistribution` and sets `TUNG_WEB_DIR=/app/web`;
  `routes/SiteRoutes.kt` serves that directory at `/app/` (every path under
  it that is not a file is the shell, `sw.js` and `index.html` revalidated)
  and the landing page at `/`, the privacy page at `/privacy` (also the
  policy link Play asks for), the terms at `/terms` (the Terms of Service
  link of Play's trader declaration) and `/delete-account` (Play's
  account-deletion link; see "Account deletion"); `server/src/main/resources/site/`, one
  `site.css` and `site.js` (the language: `?lang=`, remembered, else the
  browser's) for all of them, the share image `og.png` and the app's screens drawn
  from `SiteScreensFlowTest` in the light and the dark theme, shown by the
  page's theme, which follows the system until `theme.js`'s toggle picks one; `index.html`,
  English with Swedish swapped in by the browser's language, its font and
  icon copied from the repository's one copy into `site/` by the server's
  `processResources`). The service worker is served from `/app/`, so it
  controls `/app/` only, never the API, `/docs` or the OAuth pages. Served
  by a tung-server, the app offers that server at sign-in
  (`defaultServerUrl()`); elsewhere `DEFAULT_SERVER_URL`. **The app is
  never published on GitHub Pages** (issue #153): `kanylbullen.github.io` is
  one origin for every Pages site of the account, so a token or an AI key
  stored there is theirs too. `.github/workflows/web-pages.yml` publishes
  only `web/pages/` at `https://kanylbullen.github.io/tung/`: a "moved" page
  that revokes and forgets the old copy's token and AI key (the log stays)
  and goes to `tung.xuper.fun/app/`, and a `sw.js` that retires the old
  service worker's cache. Give the app its own origin wherever it is served. `OpenApiCoverageTest` leaves
  `SITE_PAGES` (`SecurityHeaders.kt`: the pages of `SITE_PAGE_FILES`, which `siteRoutes` serves, and the email
  links' pages), `/site` and `/app` out: pages, not API; a new page is one entry in `SITE_PAGE_FILES`. The site has no server of its
  own: everything relative, so it works under any path.

