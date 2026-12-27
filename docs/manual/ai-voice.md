## In-app AI (BYOK)

Issue #46, step 12 of `docs/architecture.md` ("AI features"), BYOK mode
only: the three MCP prompts ("Suggest a program", "Next workout", "Where have
I got stuck") as buttons on the phone, answered by the user's own provider
with the user's own key. **There is no server-side key, no operator key and no
free budget**: the call goes from the phone straight to the provider, and
tung-server never sees the key or the request.

- **core, `core/.../core/ai/`** (pure, tested): `AiRequest` (`Program`,
  `NextWorkout`, `Plateaus`, `FreeText` from voice, and `MatchExercises` from
  the import review, below); `AiContext`, built by `buildAiContext` from plain
  shapes: finished workouts of the last 90 days (at most 30, logged sets only,
  exercise key and name), routines, programs, today's date and weekday, the
  core catalogue's keys, unit kg, and `equipment` (the "My equipment" keys)
  only when the user has narrowed it; then "Suggest a program" and "Next
  workout" are told to use only exercises done with it. The shape has no field for an email, a name,
  a device id, a server URL or a note, so none can be sent. `buildAiPrompt`
  (English, framed like the server's MCP prompts, the answer's JSON shape in
  the system message, the app's language for the text fields).
  **The language is the one the app displays, by name** (issue #75): every
  prompt (`rules`, `matchRules`) says "in English" or "in Swedish" through
  `aiLanguageName(tag)` (`AiLanguage.kt`), which reads only the tag's
  language subtag and knows only the languages the app ships, anything else
  being English (the app's own fallback). The screens pass the Compose Resource
  `ai_language_tag` (`en` in `ui`'s `composeResources/values/`, `sv` in
  `values-sv/`), so it is by construction the language of the resources on
  screen; never
  `locales[0].toLanguageTag()`: a Pixel in `en-SE-u-fw-mon-…` shows English,
  and a model handed that tag wrote Swedish. A new app language adds its
  `ai_language_tag` and a name in `aiLanguageName`.
  `parseAiAnswer` + `resolveAiAnswer`: a program is routines in the shape
  `SaveRoutinePlan` takes (`ExerciseRef.ByKey` when the key is in the
  catalogue, else `ByName`), a next workout one `WorkoutPlan`, plateaus
  `{exercise, since, observation, suggestion}`; numbers outside `validate`'s
  bounds and exercises that resolve to nothing are **dropped** (counted, not
  shown), and a plan left empty is rejected. `AiWire.kt`: the OpenAI-compatible
  (`POST {base}/chat/completions`, `response_format` json when enabled) and
  Anthropic (`POST {base}/v1/messages`, `x-api-key`, `anthropic-version`)
  formats as pure request builders and response readers, and
  `checkAiBaseUrl` (the sync rule: https, or http only to localhost and
  private IP literals, for Ollama on the home network). Both ask for
  `max_tokens` = `AI_MAX_TOKENS` = 16000 (the Test in Settings asks for 1):
  Claude 5.x thinks before it answers (adaptive thinking is on when
  `thinking` is omitted, its blocks come back with empty text), and at 4096
  the thinking could use the whole limit and leave no text (issue #73). To an
  Anthropic model id matching `ANTHROPIC_EFFORT_MODELS`
  (`^claude-(haiku|sonnet|opus|fable|mythos)-5`) the request also carries
  `output_config: {effort: "low"}` (top level); older models (Haiku 4.5,
  Sonnet 4.5) reject the field, so they never get it. **Never send
  `thinking: {type: "disabled"}`**: a 400 on Opus 5.5 and Sonnet 5.5. A
  response is read with `aiReply` → `AiReply`: `Text` (thinking blocks
  skipped), `OutOfRoom` (no text with `stop_reason: max_tokens` /
  `finish_reason: length`), `Declined` (`stop_reason: refusal`, OpenAI's
  `refusal` or `content_filter`), else `Empty`; `AiWireFixturesTest` has recorded
  responses for each (`anthropic-thinking-*.json`, `anthropic-refusal.json`,
  `openai-length.json`).
- **The fourth request, `MatchExercises(names, candidates, catalogue)`**
  (`AiMatch.kt`, issue #71): the import review's unmatched names, each with
  its offline candidates (`importSuggestions`), and the core catalogue as
  `AiCatalogueEntry` (key, English name, equipment). Its context is
  `AiMatchContext` (`buildAiMatchContext`: the names, at most
  `AI_MATCH_CANDIDATES` = 5 candidates each by `key` or `extended_id` with
  name and equipment, the catalogue) and nothing else: no field for history,
  an account, a device or a server, a custom exercise is never a candidate,
  and `buildAiPrompt` hands this request to `buildAiMatchPrompt` whatever
  training context it is given (`prepare` does not even read it). The prompt
  (English, strict JSON `{matches: [{name, ref: {key}|{extended_id}|null,
  confidence: high|medium|low, note}]}`) carries the alias table's load rule:
  never map across load types, prefer the same equipment, else a low
  confidence or null. Validation (`parseMatches`, `resolveAiAnswer`): a name
  not asked about, a second entry for a name, a key outside the catalogue and
  an extended id that does not exist are dropped (counted); null is "no good
  match" and kept; an unknown confidence reads as low. The answer is
  `AiProposal.Matches` (`ProposedMatch` per name), shown on the review's rows
  and never applied by itself. `AiMatchTest` has recorded responses of both
  providers (`src/test/resources/ai/*-match.json`).
- **data, `data/.../ai/`**: `AiSettings` (provider, base URL, model, JSON
  mode, "first request shown" and "always show" flags in the `settings`
  DataStore; the key in EncryptedSharedPreferences `ai_key` through
  `TokenStore`, excluded from backups like `sync_token`); `AiClient` (its own
  Ktor client: 120 s, as answers are not streamed and a model may think
  first; no retries, no redirects, statuses mapped to `AiFailure`);
  `AiService` (`prepare` builds the context and the request
  without the key, `prepareMatch` the import review's matching request,
  `send` sends exactly that body with the key added to the
  header and maps `AiReply.OutOfRoom` to `AiFailure.OUT_OF_ROOM` ("The model
  ran out of room before answering"), `Declined` to `DECLINED` ("The model
  declined this request") and `Empty` to `NO_ANSWER`, shown like every other
  failure through `aiFailureText`, `confirm` runs the commands, `test` sends a one-token request with
  no training data). **A key belongs to the provider and address it was typed for** (issue #154): `AiSettings.save` (and the web's `WebAiSettings.save`) forgets the stored key when either changes and no new key is typed, and the screen says so (`ai_key_dropped`) instead of testing without it; the web's AI requests never follow a redirect (`postJson(followRedirects = false)`, `redirect: "manual"`, an `opaqueredirect` read as 302), as the phone's `AiClient` does not. `TungContainer(createAiKeyStore = …)` is the seam;
  `FlowTestApp.aiKeys` keeps the key in memory.
- **app**: the Assistant screen (`ui/ai/`), reached from the **last row on
  Home**; Settings → Assistant is `ui/settings/AiSection.kt`, one
  call in `AssistantSettingsScreen` (the Assistant screen's "Open settings" goes straight there). A program proposal is confirmed with "Save
  program": `SaveRoutinePlan` per routine, then `CreateProgram` (rotating)
  and `AddProgramDay` in order; the program is not activated. A next workout
  is `ApplyPlan`. Plateaus are only shown.

**Non-negotiable rules.** A call happens only on a tap, never in the
background (no WorkManager, no retry). The first request ever is shown in
full ("What is sent", the pretty-printed body and the URL; the key is in a
header and never shown) before it is sent, and the menu's "Show what is sent"
reviews every request while it is on; the import review's matching request
follows the same two rules. What is sent is training data and settings only,
and for matching only the names and the catalogue. A suggested exercise that is not in the catalogue is dropped,
not shown. Nothing is written until the user confirms, and then only through
`container.commands`. The key is never in DataStore, a log or a sync.

## Voice

Issue #48, the first half of step 13 of `docs/architecture.md` ("Voice"):
one set at a time, spoken in the active workout, with no model of our own
and no network of ours (the phone's recogniser may use its provider's when it
lacks the language offline; see "Speech" below). The grammar is tried first and never guesses; the assistant is the
fallback, and only on a tap.

- **Grammar in core, `core/.../core/voice/`** (pure, tested):
  `parseUtterance(text, VoiceLanguage, WeightUnit)` → `VoiceIntent`: `SetWeightAndReps`,
  `AdjustWeight(deltaKg)`, `AdjustReps(delta)`, `SameAgain`, `Next`, `AddSet`,
  `Done`, `Finish`, `Rest`, `Unknown(text)`. `VoiceLanguage.of(tag)` from the
  app's locale; each language has its own words (`VoiceGrammar.kt`), and the
  numbers (`SpokenNumbers.kt`) are digits, "82,5", or words up to 999
  ("sjuttiofem", "hundratjugo", "seventy-five", "two and a half", "åttio komma
  fem"). Normalised like `normalizeExerciseName` but with the diacritics kept.
  One number needs a unit ("80 kilo", "8 reps") or a half ("82,5" is a
  weight); a bare "80" is `Unknown`. Two numbers are weight then reps ("80 8",
  "80 kg 8", "80 x 8"), or reps then weight when both carry their unit.
  "plus/minus/upp/ner/up/down/add" + a number is a weight in the app's unit
  unless it says reps, kilos or pounds.
  **Never guess:** number words written apart are tried both joined and not
  ("åttio åtta", "one hundred twenty-five"), and an utterance with more than
  one reading is `Unknown` ("one hundred twenty-five reps" is also 100 × 25).
  Weights 0–999 kg in steps of 0.5 of the unit spoken, reps 0–999, else
  `Unknown`. **Pounds:** "pounds", "pound", "lbs", "lb" (Swedish "pund",
  "lb", "lbs") make a weight in pounds in either app unit, "kilo" one in
  kilos, and a weight with no unit ("vikt 80", a bare half, the plus/minus
  forms) is in the app's unit (the third argument; "Weight unit"). Every
  weight in an intent is converted to kilos (`unitToKg`), and the screen
  adds an adjustment to the stored kilos to a millionth, so "plus five" in
  pounds reads back as 5 lb more. `VoiceGrammarPoundsTest`.
  `VoiceGrammarTest` is the table (over 100 utterances) and checks every
  spoken number 0–200 in both languages; a new phrase goes in the table.
- **Speech:** `SpeechInput.listenOnce(languageTag)` (the `ui/` module's `voice/`) is a Flow of
  `Listening`, `Partial`, then one `Result` or `Error(kind)`.
  `AndroidSpeechInput` (app's `voice/`) wraps `SpeechRecognizer` (`ACTION_RECOGNIZE_SPEECH`,
  `EXTRA_PREFER_OFFLINE`, `EXTRA_PARTIAL_RESULTS`) and answers `UNAVAILABLE`
  when `isRecognitionAvailable` is false, which on Android 11+ needs the
  `<queries>` entry for `android.speech.RecognitionService` in the manifest.
  **The language is the app's, never the phone's locale:** the screen passes
  the resource `voice_language_tag` (`en`, `sv`), which also picks the
  grammar, and `recognizerAttempts` (`RecognizerLanguage.kt`,
  `RecognizerLanguageTest`) turns it into the variants to try: on Android 13+
  what `checkRecognitionSupport` says is installed (offline), then online
  (asked once per `AndroidSpeechInput`, 1.5 s at most, and then listening
  goes to a second recogniser, since the check may still run in the first);
  without an answer the system locale's region when its language is the
  app's (`sv-SE`), else the language's usual one (`en-US`), offline, then
  online, then the bare language. A language error (12 or 13, no pack for
  that variant) moves on to the next attempt in a new recogniser 150 ms
  later (the service tears its session down after the error), and after the
  last one the echo says the phone lacks the language (`LANGUAGE`, fatal for
  hands-free). Recognisers are destroyed only when the turn ends: the
  platform keeps one service connection per app, and destroying one cut off
  the next before it listened. **The online attempt sends audio to the
  recogniser's provider** (usually Google); the privacy page says so, and
  the web's `SpeechRecognition` in Chrome always does. Before this, a Pixel in English with a
  Swedish region asked for `en-SE-u-fw-mon-…`, Google's offline recogniser had
  only `en-US`, failed with error 12, and the echo said the phone had no
  speech recognition at all (2026-11-02). `AndroidSpeechInputTest` runs the
  real class over Robolectric's recogniser.
  The factory is `TungApp.createSpeechInput()`, an open function the flow
  tests' `FlowTestApp` overrides with `FakeSpeechInput` (`say`, `fail`); it is
  deliberately not a `TungContainer` seam, since nothing in `data/` hears.
  `RECORD_AUDIO` is asked for the first time the mic is used, through
  `WorkoutPlatform.withMicrophone`.
- **The mic, `ui/workout/`:** a round button left of Log set, as tall as it,
  accent outline, filled while listening (`VoiceControls.kt`). `voiceAction`
  (`VoiceActions.kt`, pure, `VoiceActionsTest` without Robolectric) decides
  what an intent does on the current set from the UI state; the screen runs it
  through the ViewModel's own functions, so every write is the usual command:
  values are `SetWeight`/`SetReps` (an adjustment added and clamped to
  0–999), `Done` is exactly the Log set button (`LogSet`, which adds no set,
  rest timer, or the reps sheet when the set has none; with no set left to log
  it adds nothing either and echoes "There is no set to log", while the
  button offers Add set), `SameAgain` copies the set before it in
  the same exercise and logs (with none before it, nothing: last session is
  not guessed), `Next` selects the set a tick would move to without logging,
  `AddSet` is `AddSet`, `Rest` starts the rest timer, `Finish` opens the finish
  dialog. `applyVoice` runs the writes and the log in one coroutine on
  `viewModelScope`. The echo line above the buttons shows what was understood
  ("80 × 8 logged") or not ("Didn't catch that: '…'") for 3 s, the partial
  text while listening.
- **Hands-free** (long press on the mic): `VoiceController` listens again 1 s
  after each result and shows the "Listening" chip; a `CONFIRM` haptic
  (`CLOCK_TICK` below Android 11) per intent that changed something. It stops
  on a tap on the chip or the mic, on leaving the screen (it runs on the
  screen's composition scope) or the app going to the background (`ON_STOP`),
  on "finish workout", on a fatal error (no recogniser, no permission) and
  after three other errors in a row. Silence is not an error: between sets the
  phone mostly hears nothing. No foreground service; the screen is already
  kept on.
- **The assistant link:** on `Unknown` with the assistant set up
  (`AiConfig.configured`), and only when the words could be a workout
  (core's `worthAskingAssistant`: a number and a word of three letters or
  more that is not the grammar's own, most likely an exercise, as in
  "bänkpress tre set åttio kilo"), the echo offers "Ask the assistant" for
  8 s. The assistant can only answer with a workout to add, so a misheard
  set ("Europe's" for "ten reps") gets no offer: it would send the history
  and spend the user's tokens for an empty plan. The web follows the same
  rule. It
  opens the Assistant screen with the transcript (`assistant?ask=…`), which
  asks `AiRequest.FreeText(text)` once: the next-workout schema and parser,
  the transcript as a JSON string in the question. The rules of "In-app AI
  (BYOK)" hold unchanged: the request goes on that tap, the first one is shown
  in full first, and "Start this workout" applies the plan with `ApplyPlan`.

