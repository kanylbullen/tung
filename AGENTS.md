# Tung — agent instructions

Strength training log for Android, with a Wear OS app, an iPhone and Apple
Watch app, a web app and an optional sync server. Kotlin throughout. Local
first: the app works fully without a network or an account.

This file is the shared entry point for every coding agent (Claude Code,
Antigravity, OpenCode). It is deliberately short: Antigravity cuts an
instruction file off at 24,000 bytes. The detail is in `docs/manual/`.

## Before you change anything

1. Read the manual files for the area you touch (table below), plus
   `docs/manual/traps.md`. They hold rules that are not visible in the code.
2. Paths in the manual are relative to the repository root.
3. A reference such as `(CLAUDE.md, "Wear")` in a comment or a document means
   the section with that heading in `docs/manual/`.

| You are touching | Read in `docs/manual/` |
|---|---|
| Anything: language, adding a translation, stack and versions | `overview.md` |
| Modules, what goes where (`core`, `data`, `ui`, `app`) | `layers.md` |
| Home, Settings, weight unit | `home-settings.md` |
| Routines, programs | `routines-programs.md` |
| Active workout, Log set, rest timer | `workout.md` |
| Ids, `updatedAt`, exercise names, muscles, the catalogue | `catalogue.md` |
| Picker, Exercises tab, Progress, workout summary | `exercises-progress.md` |
| Any change to training data | `commands.md` |
| Sync, account, sign-in, database schema | `sync.md` |
| Wear OS, Apple Watch | `watches.md` |
| Ongoing notification, push, Health Connect | `ongoing-health.md` |
| Import from other apps | `import.md` |
| In-app AI, voice | `ai-voice.md` |
| Server, API, MCP, OAuth | `server.md` |
| Web app | `web.md` |
| Building, CI checks, flow tests | `build-test.md` |
| UI, copy, colours | `design.md` |
| The automated PR review in GitHub Actions | `review-fleet.md` |
| Known traps (always read) | `traps.md` |

## Commands

On Windows use `gradlew.bat` for `./gradlew`. `JAVA_HOME` and `ANDROID_HOME`
must point at a JDK 21 and an Android SDK.

```sh
./gradlew assembleDebug test --no-daemon          # build and all unit tests (server tests need Docker)
./gradlew :core:jvmTest --no-daemon               # core only, fast
./gradlew :app:testDebugUnitTest --tests 'io.github.kanylbullen.tung.flows.*' --no-daemon   # screen flows
./gradlew :core:compileKotlinIosArm64 :data:compileKotlinIosArm64 :ui:compileKotlinIosArm64 --no-daemon   # commonMain stays iOS-clean
./gradlew :web:jsBrowserDistribution :web:jsBrowserTest --no-daemon   # web app
./gradlew :server:run                             # server, needs DATABASE_URL
```

## Rules that always apply

- English in code, comments, documentation, commit messages and pull
  requests. UI strings only in resources, English and Swedish.
- `core/src/commonMain` has no `android.*`, `androidx.*`, `java.*` or
  `javax.*` imports.
- Every change to training data is a command; a ViewModel never calls a
  repository to mutate, and `app/` and `wear/` never touch Room.
- Every database schema change needs a version bump, a committed schema JSON,
  a migration and a `MigrationTest` case. Installed phones are never wiped.
- Command wire names and catalogue keys never change once they exist.
- One Gradle process at a time, with `--no-daemon`.
- A broken flow test is a UI bug until proven otherwise.
- The repository is public. No secrets, personal data or private
  infrastructure details in files, commits or pull requests.

## Git, pull requests and review

- Work on a branch and open a pull request. `main` requires the check
  `CI passed`.
- Every pull request gets an AI review before it is merged. Pick the review
  and the model by size and risk. Changes to auth, secrets, cryptography,
  deploy or production scripts, or signing get a security review and the
  strongest model.
- Do not merge, release or deploy unless the owner has said so. The only
  exception is what the owner has set up separately for a tool: an agent does
  not invent its own.

## Keeping this current

- A change and the manual section it makes stale go in the same pull request.
- Keep this file under 24,000 bytes; detail belongs in `docs/manual/`.
- Lasting decisions go in `docs/decisions.md`. Work in progress is tracked in
  GitHub issues and pull requests, not in files.
- Repeatable procedures are skills in `.agents/skills/` (`release`, `deploy`,
  `review`). `.claude/skills/` is a copy for Claude Code: edit the original,
  then run `scripts/check-agent-context.sh --sync`.
