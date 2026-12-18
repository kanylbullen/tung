# Threat model: Tung
<!-- threat-model-format: 1 -->

## System
Tung is an offline-first strength training log shipping as Android (`app/`), Wear OS (`wear/`), iOS (`iosApp/`, `ui/`, `data/`), and Kotlin/JS PWA (`web/`) clients over shared domain rules (`core/`), plus an optional self-hostable Ktor/Exposed/Postgres backend (`server/`) exposing REST, row-level sync, OAuth 2.1, and MCP (`/mcp`).
The project operates a public multi-tenant instance (`https://tung.xuper.fun`) behind a TLS reverse proxy / Cloudflare Tunnel with `TUNG_TRUST_PROXY=true`, `TUNG_CLIENT_IP_HEADER=CF-Connecting-IP`, and `TUNG_PUSH_ALLOW_PRIVATE=false` (optional Google/Apple Sign-In, Resend email, FCM/APNs push configured per deployment), while self-hosters run the same GHCR Docker image via `deploy/docker-compose.yml`.
Does not ship: `data-fixtures/`, `**/src/*Test/**`, `docs/`, `catalog/tools/`, and `scripts/`.

## Principals
- P1 Unauthenticated internet client: anyone reaching public server endpoints (`/api/v1/auth/*`, `/api/v1/link/claim`, `/api/v1/testers`, `/oauth/*`, `/verify-email`, `/reset-password`, `/`, `/app/`, `/docs`). Controls: HTTP headers, paths, query/form/JSON bodies, OAuth client registration metadata. Trusted for: nothing.
- P2 External contributor / PR author: anyone opening a pull request or fork on the public GitHub repository. Controls: PR diffs, branch names, file contents in `pr-tree/`, PR comments. Trusted for: nothing.
- P3 Authenticated user (unconfirmed or confirmed account, `read`/`write` API tokens, OAuth MCP grants, linked Wear OS devices): anyone signed in via password, Google, or Apple. Controls: training data, sync batches, command/MCP arguments, feedback text/screenshots, UnifiedPush URLs, client server/AI URLs, BYOK AI keys, imported CSV files. Trusted for: reading/mutating only their own training data (when email-confirmed and within token scope), bounded feedback, and managing their own tokens/push endpoints.
- P4 Local co-resident app / paired Wear OS device: another Android app or Bluetooth-paired watch interacting with exported Android components (`WearSyncService`, `TungUnifiedPushReceiver`, `PhoneStateListenerService`, `HealthPermissionsActivity`). Controls: Wearable Data Layer messages/DataItems and broadcast intents. Trusted for: triggering sync nudges or active-workout watch commands only.
- P5 Server admin (`TUNG_ADMIN_EMAILS` with proven address ownership and a `write` token): instance administrators. Controls: `/api/v1/admin/*`, `/api/v1/testers` admin routes, MCP admin feedback tools. Trusted for: viewing user metadata (not training logs), triaging/deleting feedback, managing tester sign-ups, and deleting non-admin user accounts from a sign-in session.
- P6 Instance operator / repository maintainer: controls server environment variables, Postgres, reverse proxy TLS/IP headers, FCM/APNs/Resend keys, and repository `main`/release pipelines. Trusted for: infrastructure, secrets, and deployment configuration.

## Assets
- A1 Account credentials and tokens: Argon2id hashes, `tung_` bearer tokens, `tungr_` refresh tokens, OAuth codes, email verify/reset tokens, 6-digit watch link codes. Compromise yields account takeover.
- A2 User training data and personal metadata: workouts, sets, routines, programs, Health Connect heart rate/calories, emails, feedback messages/screenshots. Compromise violates privacy or data integrity.
- A3 Server perimeter, availability, and quotas: internal/LAN/cloud-metadata hosts behind the server, Postgres disk/memory, Resend mail quota, FCM/APNs keys. Compromise enables SSRF or DoS.
- A4 Client-held secrets and local logs: sync session token and BYOK AI API key in Android Keystore, iOS Keychain, or browser IndexedDB/localStorage. Compromise exposes accounts and paid AI keys.
- A5 CI/CD secrets and release artifacts: `OPENROUTER_API_KEY`, `GITHUB_TOKEN`, GHCR server image (`ghcr.io/kanylbullen/tung-server`), Play/App Store builds. Compromise leaks secrets or poisons releases.

## Wanted
- W1 Account takeover or authentication bypass — obtaining a session, API token, OAuth grant, or password reset for another user, or surviving provider-handover/reset eviction races. Where: S1, S3. Why: compromises A1 and A2.
- W2 Cross-user data access or privilege escalation — reading, modifying, or deleting another user's training data, tokens, or push endpoints, or reaching admin routes/MCP tools as a non-admin or `read` token. Where: S2, S3, S4. Why: breaks tenant and role isolation protecting A2.
- W3 Server-side request forgery (SSRF) or internal network probing through user-supplied UnifiedPush endpoints or outbound server HTTP calls. Where: S4. Why: compromises A3 on multi-tenant instances.
- W4 Cross-site scripting (XSS), CSRF, or token/AI-key exfiltration across the web PWA, server-rendered HTML (`/oauth/*`, `/verify-email`, `/reset-password`, `/docs`), or client redirect/cleartext handling. Where: S3, S5, S6. Why: compromises A1 and A4.
- W5 Unauthenticated or low-cost resource exhaustion / quota abuse — filling disk/memory via feedback uploads, sync batches, or OAuth registrations, or bypassing IP rate limits via proxy headers. Where: S1, S2, S3, S4. Why: degrades A3.
- W6 CI/CD secret exfiltration or untrusted PR code/prompt-injection execution in GitHub Actions workflows (including the LLM PR review fleet). Where: S8. Why: compromises A5.
- W7 Client-side local IPC abuse or backup/cleartext secret leakage on Android, Wear OS, or iOS. Where: S6, S7. Why: compromises A4 and local A2.

## Not wanted
- N1 Storing the web PWA session token or BYOK AI key in browser `IndexedDB`/`localStorage` without a concrete XSS or origin-isolation defect to read it.
  Reason: accepted risk (browsers lack a hardware keystore; protection relies on CSP and XSS prevention). Source: `web/src/jsMain/kotlin/io/github/kanylbullen/tung/web/sync/WebSettings.kt` and owner decision.
- N2 Lack of SSRF or TLS enforcement when self-hosted LAN opt-ins are explicitly enabled (`TUNG_PUSH_ALLOW_PRIVATE=true`, or client `http://` to `localhost`/private IP literals).
  Reason: accepted risk (intentional opt-in for single-tenant/home-lab operators who trust their LAN). Source: `server/README.md`, `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/sync/ServerUrl.kt`, and owner decision.
- N3 Temporary denial of service on `POST /api/v1/link/claim` caused by exhausting the global failed-claim budget (`LINK_CLAIM_FAILURES_PER_TTL`).
  Reason: accepted risk (deliberate trade-off to bound guessing against 6-digit watch link codes). Source: `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/LinkRoutes.kt` and owner decision.
- N4 Vulnerabilities requiring a misconfigured operator environment or malicious operator (`P6`, e.g., `TUNG_TRUST_PROXY=true` with no trusted proxy in front), or denial of service requiring an authenticated server admin (`P5`).
  Reason: trusted principal / handled by operator configuration. Source: `server/README.md` and owner decision.

## Validation
- V1 A finding must name the principal (`P1`–`P6`), entry point, attacker-controlled input, source path to the sink, and the violated invariant or concrete security outcome.
- V2 Server tests run via `./gradlew :server:test --no-daemon` (requires Docker/Testcontainers Postgres), including `AuthTest`, `TokenTest`, `AdminTest`, `OAuthTest`, `McpTest`, `McpAdminTest`, `PushEndpointsTest`, `PushSenderTest`, `FeedbackTest`, `LinkTest`, `SecurityHeadersTest`, `ClientAddressTest`, `SyncTest`, `DeleteAccountTest`, `EmailVerificationTest`, `PasswordResetTest`, and `OpenApiCoverageTest`.
- V3 Core, client, web, and fleet-script tests run without Docker via `./gradlew :core:allTests :data:testDebugUnitTest :app:testDebugUnitTest :wear:testDebugUnitTest :web:jsTest` plus `.github/review-team/scripts/test-resolve-pr.sh` and `.github/review-team/scripts/test-build-comment.sh`.
- V4 `OpenApiCoverageTest` enforces route parity with `server/src/main/resources/openapi/openapi.yaml`.

## Surfaces

### S1 Authentication, accounts, sessions, and device linking
- paths: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Accounts.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Passwords.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Tokens.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/auth/**`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/LinkRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Mail.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/ClientAddress.kt`
- reached by: P1, P3, P5
- input: Email/password credentials, Google/Apple ID tokens, bearer tokens, 6-digit watch link codes, password-change and account-deletion bodies, proxy client-IP headers.
- invariants:
  - I1 Passwords use Argon2id with constant-time verification and dummy-hash equalization on unknown or passwordless accounts. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Passwords.kt` `Passwords.hash`, `Passwords.verify`; `Accounts.kt` `Accounts.verifyCredentials`.
  - I2 Session, API, and email tokens are stored only as SHA-256 digests; user-created tokens cannot take reserved names (`session`, `watch`, `mcp:*`); `deleteAccount`, `deleteAccountAsAdmin`, `signOutOthers`, and `changePassword` require a `session` token. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Tokens.kt` `Tokens.hash`; `Accounts.kt` `Accounts.createToken`, `Accounts.requireSession`.
  - I3 Google/Apple ID tokens require RS256 JWKS signature verification plus `iss`, `aud`, `exp`, `iat`, and `email_verified`; provider handover and password reset run under `lockUser` and revoke prior tokens, refresh tokens, OAuth codes, link codes, and push endpoints, while concurrent credential issuance re-checks live state. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/auth/IdTokens.kt` `IdTokens.verify`; `Accounts.kt` `Accounts.resolveProviderUser`, `Accounts.endAccess`, `Accounts.requirePassword`; `Tokens.kt` `requireLiveToken`.
  - I4 Public auth endpoints and `/api/v1/link/claim` rate-limit by client address (IPv6 `/64`); link claims enforce a global failure cap (`LINK_CLAIM_FAILURES_PER_TTL`) and atomic single-use update under `lockUser`. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Application.kt` `AUTH_RATE_LIMIT`; `ClientAddress.kt` `clientKey`; `routes/LinkRoutes.kt` `linkRoutes`.
- sinks: Postgres account/token mutations and cascade deletes, outbound Resend emails.

### S2 REST API, row-level sync, and command execution
- paths: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Routes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/CommandRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/RoutineRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/ProgramRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/SyncStore.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/SyncValidation.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/WorkoutStore.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/ExerciseStore.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/RoutineStore.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Validation.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/command/**`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Database.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/BodyLimit.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Dto.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Errors.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Json.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Tables.kt`, `server/src/main/resources/db/migration/**`, `server/src/main/resources/openapi/**`, `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/command/**`, `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/sync/**`
- reached by: P3 (P1 only for `/healthz`, `/openapi.yaml`, `/docs`, `/api/v1/auth/methods`)
- input: Workout/exercise/routine/program JSON, `/api/v1/commands/{name}` JSON, `/api/v1/sync` row batches, path IDs, query params.
- invariants:
  - I5 Every training-data route requires a valid bearer token, confirmed email (when mail is configured), and `write` scope for mutations (including non-empty sync pushes). Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Routes.kt` `RequireWriteScope`, `RequireConfirmedEmail`, `apiRoutes`; `routes/CommandRoutes.kt` `commandRoutes`.
  - I6 All training-data queries and writes scope rows to `principal.userId`, serialize writes per user via `lockUser`, verify parent ownership, and keep shared catalogue rows (`user_id IS NULL`) immutable. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Database.kt` `lockUser`; `SyncStore.kt` `SyncStore.sync`, `SyncStore.checkParents`; `WorkoutStore.kt` `WorkoutStore.put`.
  - I7 Sync batches and commands enforce body limits (`SYNC_MAX_BODY_BYTES`, `MAX_COMMAND_BODY_BYTES`), row caps (`SYNC_MAX_ROWS`), UUID checks, and domain range validation before writing. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/BodyLimit.kt` `RequestBodyLimit`; `Routes.kt` `receiveSyncRequest`; `SyncValidation.kt` `validateSync`; `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/command/Validation.kt` `validate`.
- sinks: Postgres reads/writes, advisory locks, JSON export responses, push triggers.

### S3 OAuth 2.1 authorization server and MCP endpoint
- paths: `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/OAuthRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/oauth/**`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/McpRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/mcp/**`
- reached by: P1 (OAuth discovery, registration, authorize, token), P3 and P5 (authenticated `/mcp`)
- input: RFC 7591 registration JSON, `/oauth/authorize` params/forms, Google GIS POST credentials, PKCE verifiers, refresh tokens, `/mcp` JSON-RPC 2.0 messages.
- invariants:
  - I8 Client registration blocks forbidden redirect schemes, fragments, and non-loopback `http://`; authorization requires exact registered `redirect_uri` match, PKCE S256, `SameSite=Strict` double-submit CSRF cookie (`tung_oauth_csrf`), and HMAC-signed state/ticket (`GoogleConsent`) on Google consent. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/OAuthRoutes.kt` `validRedirectUri`, `checkAuthorization`, `oauthRoutes`; `oauth/GoogleConsent.kt` `GoogleConsent.readState`, `GoogleConsent.readTicket`.
  - I9 Authorization codes are single-use (5 min) and PKCE-verified; replaying a used code or rotated refresh token revokes the entire grant (`revokeGrant`), and confidential client secrets use constant-time comparison. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/oauth/OAuthStore.kt` `OAuthStore.exchangeCode`, `OAuthStore.refresh`, `OAuthStore.secretMatches`, `OAuthStore.revokeGrant`.
  - I10 `/mcp` enforces confirmed bearer auth, `McpSessions` ownership per `userId`, `write` scope on command tools, and `FeedbackStore` admin checks on admin tools. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/McpRoutes.kt` `mcpPrincipal`, `McpSessions.touch`; `mcp/TungMcp.kt` `TungMcp.runCommand`, `TungMcp.registerAdminTools`.
  - I11 Consent HTML escapes all dynamic values and sends a route-specific CSP and `no-store`. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/oauth/ConsentPage.kt` `ConsentPage.escape`; `routes/OAuthRoutes.kt` `respondPage`.
- sinks: HTML consent pages, OAuth redirects, API/refresh token issuance, MCP command execution and admin feedback reads.

### S4 Push notifications, feedback uploads, testers, and admin routes
- paths: `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/PushRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/push/**`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Admin.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Feedback.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/TesterRoutes.kt`
- reached by: P1 (`POST /api/v1/testers`), P3 (push endpoints, feedback submission), P5 (`/api/v1/admin/*`, tester admin routes)
- input: Push endpoint URLs/tokens, feedback text and base64 screenshots, tester emails, admin user-deletion and moderation calls.
- invariants:
  - I12 UnifiedPush URLs require `https://` and non-internal resolved IPs (blocking loopback, RFC 1918, link-local/169.254.169.254, CGNAT, ULA, multicast) unless `TUNG_PUSH_ALLOW_PRIVATE=true`; checked at registration and send time, with redirects off, fixed body `{"type":"sync"}`, 5 s timeout, and 1 KiB response cap. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/push/EndpointGuard.kt` `EndpointGuard.refusal`, `isInternal`; `push/PushStore.kt` `PushStore.register`; `push/PushSender.kt` `pushHttpClient`, `UnifiedPushSender.send`.
  - I13 Admin endpoints require `TUNG_ADMIN_EMAILS` membership with proven address ownership and a `write` token; `deleteAccountAsAdmin` also requires a `session` token, email confirmation, and blocks deleting admins. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Admin.kt` `Admins.require`, `Admins.isAdmin`; `Accounts.kt` `Accounts.deleteAccountAsAdmin`.
  - I14 Feedback enforces upload concurrency (`MAX_FEEDBACK_UPLOADS`), body/image/per-user/per-address/global caps, magic-byte sniffing (`image/png`, `image/jpeg`, `image/webp`), and `X-Content-Type-Options: nosniff` on served screenshots. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Feedback.kt` `feedbackRoutes`, `FeedbackStore.create`, `FeedbackStore.decodeImage`, `FeedbackStore.imageType`, `adminFeedbackRoutes`.
- sinks: Outbound HTTP POSTs to UnifiedPush URLs, FCM/APNs requests, Postgres `bytea` storage and image responses, account deletion.

### S5 Server-hosted pages, security headers, and Kotlin/JS web PWA
- paths: `server/src/main/kotlin/io/github/kanylbullen/tung/server/routes/SiteRoutes.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/SecurityHeaders.kt`, `server/src/main/resources/site/**`, `web/src/jsMain/**`, `web/pages/**`
- reached by: P1, P3, P5
- input: Email verification/reset tokens, user-entered server and BYOK AI URLs/keys, synced training data, feedback screenshots, Google/Apple JS sign-in callbacks.
- invariants:
  - I15 Every response gets path-scoped `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, and `Strict-Transport-Security` over HTTPS; `/verify-email` and `/reset-password` send `Referrer-Policy: no-referrer`, `Cache-Control: no-store`, escape `@token@`, and require POST to act. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/SecurityHeaders.kt` `SecurityHeaders`, `contentSecurityPolicy`; `routes/SiteRoutes.kt` `siteRoutes`, `htmlAttribute`.
  - I16 Web BYOK AI calls disable redirects (`followRedirects = false`) to protect `Authorization`/`x-api-key` headers; admin screenshot previews validate blob MIME type before `createObjectURL`; switching accounts pauses before uploading another user's IndexedDB data. Enforced: `web/src/jsMain/kotlin/io/github/kanylbullen/tung/web/sync/Http.kt` `send`, `fetchObjectUrl`; `web/ai/WebAi.kt` `sendAi`; `web/sync/WebSignIn.kt` `WebSignIn.accept`.
- sinks: DOM rendering, IndexedDB/localStorage holding session token and BYOK key, browser `fetch`, `/app/sw.js` service worker.

### S6 Mobile and watch clients (Android, Wear OS, iOS) and local IPC
- paths: `app/src/main/**`, `wear/src/main/**`, `data/src/**`, `ui/src/**`, `iosApp/**`, `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/wear/**`
- reached by: P3, P4
- input: Settings (server URL, BYOK AI URL/key), server sync payloads, Wearable Data Layer messages (`/tung/cmd`, `/tung/sync`, `/tung/active_workout`), push broadcasts, Health Connect data, speech input.
- invariants:
  - I17 Sync tokens and BYOK AI keys are stored in Android Keystore-backed `EncryptedSharedPreferences` (excluded from backups) or iOS Keychain (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`). Enforced: `data/src/androidMain/kotlin/io/github/kanylbullen/tung/sync/EncryptedTokenStore.kt` `EncryptedTokenStore`; `app/src/main/res/xml/data_extraction_rules.xml`, `backup_rules.xml`; `data/src/iosMain/kotlin/io/github/kanylbullen/tung/sync/KeychainTokenStore.kt` `KeychainTokenStore.write`.
  - I18 Sync and BYOK AI URLs require `https://` except `localhost` and non-octal loopback/link-local/RFC 1918/ULA IP literals; native BYOK AI HTTP clients disable redirects and retries. Enforced: `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/sync/ServerUrl.kt` `checkServerUrl`; `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/ai/AiWire.kt` `checkAiBaseUrl`; `data/src/androidMain/kotlin/io/github/kanylbullen/tung/ai/AiHttpClient.android.kt` `aiHttpClient`; `data/src/iosMain/kotlin/io/github/kanylbullen/tung/ai/AiHttpClient.ios.kt` `aiHttpClient`.
  - I19 Push receivers only enqueue authenticated sync and ignore payload content; Wear Data Layer commands deduplicate `commandId`, range-check values, and target only the active workout. Enforced: `data/src/androidMain/kotlin/io/github/kanylbullen/tung/push/PushReceivers.kt` `onPushReceived`; `app/src/main/kotlin/io/github/kanylbullen/tung/wear/WearCommandHandler.kt` `WearCommandHandler.handle`, `applyOnce`.
- sinks: Local Room/SQLite DB, outbound network calls carrying tokens/keys, Health Connect APIs, exported Android components (`WearSyncService`, `TungUnifiedPushReceiver`, `PhoneStateListenerService`).

### S7 Client-side parsers (CSV imports, voice grammar, AI output)
- paths: `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/importing/**`, `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/voice/**`, `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/ai/**`
- reached by: P3 (third-party CSV exports, speech transcripts, external/BYOK LLM JSON replies)
- input: Jefit/Strong CSV text, dictated text, LLM completion JSON.
- invariants:
  - I20 AI workout/program replies are parsed against numeric limits and resolved to known catalogue keys before proposing commands, applied only after user confirmation; AI prompts exclude email, name, and device IDs (`AiContext`). Enforced: `core/src/commonMain/kotlin/io/github/kanylbullen/tung/core/ai/AiAnswer.kt` `parseAiAnswer`, `resolveAiAnswer`; `web/src/jsMain/kotlin/io/github/kanylbullen/tung/web/ai/WebAi.kt` `WebAi.send`, `WebAi.confirm`.
- sinks: CPU/memory during parsing, local DB writes via `CommandHandler` or import commit.

### S8 Server configuration, deployment, and CI/CD pipelines
- paths: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Config.kt`, `server/src/main/kotlin/io/github/kanylbullen/tung/server/Application.kt`, `server/src/main/resources/logback.xml`, `server/Dockerfile`, `deploy/**`, `.github/workflows/**`, `.github/review-team/**`, `scripts/**`
- reached by: P2 (untrusted PR diffs/code read by CI and PR review fleet), P6 (operator config and releases)
- input: Environment variables, Docker build context, PR diffs and `pr-tree/` checkouts.
- invariants:
  - I21 Server startup fails closed on invalid security config (`TUNG_CLIENT_IP_HEADER` without `TUNG_TRUST_PROXY=true`, partial APNs config, `TUNG_RESEND_API_KEY` without `TUNG_MAIL_FROM` + `TUNG_PUBLIC_URL`, non-`https://` `TUNG_TESTER_GROUP_URL`), and the container runs as non-root user `tung`. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Config.kt` `ServerConfig`, `ServerConfig.fromEnv`; `server/Dockerfile` `USER tung`.
  - I22 Forwarded IP resolution ignores RFC 7239 `Forwarded`, uses only the last `X-Forwarded-For` entry (or `TUNG_CLIENT_IP_HEADER`), and stays off unless `TUNG_TRUST_PROXY=true`. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Application.kt` `Application.module` (`XForwardedHeaders`).
  - I23 `pr-review-fleet.yml` runs only on `schedule`/`workflow_dispatch` (never `pull_request`), executing `.github/**` from the trusted ref while isolating PR code in `pr-tree/` as data; `ci.yml` restricts token permissions to `contents: read`. Enforced: `.github/workflows/pr-review-fleet.yml`; `.github/workflows/ci.yml`.
- sinks: Runtime trust configuration, GHCR image publication, PR comments, OpenRouter API calls (`OPENROUTER_API_KEY`).

## Global invariants
- G1 Request bodies are capped before parsing (`DEFAULT_MAX_BODY_BYTES` 1 MiB, `PUBLIC_MAX_BODY_BYTES` 64 KiB, `MAX_COMMAND_BODY_BYTES` 256 KiB, `MAX_MCP_BODY_BYTES` 1 MiB, `SYNC_MAX_BODY_BYTES` 8 MiB, `MAX_FEEDBACK_BODY_BYTES` 18 MiB) on both `Content-Length` and stream read. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/BodyLimit.kt` `RequestBodyLimit`, `bodyLimit`; `Application.kt` `Application.module`.
- G2 Server database access uses parameterized Exposed DSL or JDBC `PreparedStatement` queries with no user input interpolated into SQL. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/SyncStore.kt`, `Admin.kt`, `Feedback.kt`, `WorkoutStore.kt`.
- G3 CORS enables `anyHost()` without cookies (`allowCredentials` unset); API auth uses `Authorization: Bearer` tokens only, and browser cookies are limited to the `HttpOnly`, `SameSite=Strict` OAuth CSRF cookie (`/oauth`). Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/Application.kt` `CORS`; `routes/OAuthRoutes.kt` `csrfToken`.
- G4 Push payloads and push failure logs never include training content, full UnifiedPush capability URLs, or push tokens. Enforced: `server/src/main/kotlin/io/github/kanylbullen/tung/server/push/PushSender.kt` `PUSH_BODY`, `describe`, `endpointHost`.
