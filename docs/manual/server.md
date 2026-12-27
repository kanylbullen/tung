## Server

`server/` is the Gradle module for tung-server, the optional backend
(`docs/architecture.md`, steps 5 and 6). Package
`io.github.kanylbullen.tung.server`, run with `./gradlew :server:run` (needs
`DATABASE_URL`; see `server/README.md` for the environment), shipped as
`server/Dockerfile` with `deploy/docker-compose.yml`. **The image is
published** to `ghcr.io/kanylbullen/tung-server` by
`.github/workflows/server-image.yml` (amd64 and arm64, each built natively
on its own runner and joined into one manifest): `latest` and `sha-<7>` from
`main`, `1.2.3` and `1.2` from a tag `v1.2.3`; pushes that touch only the
phone, watch, iPhone or docs are skipped. The compose file pulls it
(`TUNG_VERSION` pins one, `pull_policy: missing`), and `--build` still builds
from the checkout.

- **Stack:** Ktor 3.0.3 on Netty (content negotiation with kotlinx JSON,
  bearer auth, call logging, status pages, CORS, rate limit, Swagger UI),
  Exposed 0.56 DSL (not DAO) over HikariCP and Postgres 17, Flyway 10
  migrations in `src/main/resources/db/migration/` run on start, Argon2id from
  Bouncy Castle (pure Java, no native library in the image), logback.
  Bytecode 17, run on JRE 21.
- **Depends on `:core` and never on `:app`.** Domain rules come from core:
  the catalogue (`CoreCatalog.parse` of `catalog/core.json`, copied into the
  classpath as `/catalog/core.json` by `processResources`, so there is one
  file), ids (`catalogExerciseId`), `isLogged` for finish, and
  `core.command.validate` for weight, reps, rest and names, so the API accepts
  exactly what a command does. Anything the server needs from the app moves
  into core first.
- **Data is keyed by `(user_id, id)`**, never `id` alone, with the client's
  ids: one user can never write into another's rows, and another user's id is
  a 404. Catalogue exercises have `user_id NULL`; a user's row with a
  catalogue id is their copy (made when they set its rest time) and shadows
  the catalogue for them. Every user table has `updated_at` and `deleted_at`.
  Routines and programs (V2) mirror the app's entities; sync, the command
  handler and their REST routes write them, the export, the REST routes and
  the MCP read tools read them.
- **The row rule:** a write replaces a stored row only when its `updated_at`
  is strictly newer; equal or older is ignored per row (`upsert … where
  updated_at < incoming`). `PUT /api/v1/workouts/{id}` applies it to the
  workout, each exercise and each set separately, and tombstones stored
  children missing from the body only when they are older than the body's
  workout `updated_at`. Deletes are tombstones, never `DELETE`. A tombstone
  keeps no content (V17, issue #148): a trigger on workouts, sets, routines
  and programs clears a row's values whenever it is written with
  `deleted_at` set (nullable columns to NULL, others to `''`, 0 or false),
  keeping the keys, so no delete path can forget it. Exercises keep their
  name: history names deleted own ones. Server-made
  changes (finish, delete, PATCH) stamp `max(now, stored + 1)`. Sync uses
  exactly this rule; do not add a write path that bypasses it.
- **Routines and programs over REST** (`routes/RoutineRoutes.kt`,
  `routes/ProgramRoutes.kt`, writes in `RoutineStore.kt`, issue #42):
  `GET/POST /api/v1/routines`, `GET/PUT/DELETE /api/v1/routines/{id}` and the
  same for `/programs`, nested like the workouts API (exercises, days).
  `POST` and `PUT` are the row rule exactly as `PUT /workouts/{id}`: per
  routine and per routine exercise (program and day), missing children
  tombstoned only when older than the body's parent `updated_at`; `POST`
  takes the body's id or makes one and is 409 `already_exists` for an id the
  user has or had; a missing `last_used_at` keeps the stored one; exercise
  ids must be visible (`unknown_exercise`), day routines live
  (`unknown_routine`). `DELETE` is core's `delete_routine`/`delete_program`
  through the command handler, so the cascades (routine exercises, the
  program days that use a routine) are the app's and there is no third
  write path. Writes call `ChangeNotifier.changed` (the handler does it for
  deletes).
- **At most one active program, across devices.** Two devices can each
  activate a program offline and push `is_active = true`.
  `resolveActivePrograms` (`RoutineStore.kt`) runs inside the sync
  transaction after a push that carried programs, and after `POST`/`PUT
  /programs`: of the user's live active programs the newest `updated_at`
  stays active (a tie goes to a row just written, then the lowest id) and the
  others get `is_active = false` with `GREATEST(now, updated_at + 1)`, so the
  trigger gives them a new `seq` and the losing device gets the correction
  on its next pull (or in the same answer when its own push lost).
- **Sync** (`POST /api/v1/sync`, `SyncStore.kt`, validation in core's
  `sync/SyncValidation.kt`, protocol types in `core/.../sync/SyncProtocol.kt`,
  shared with the app): one transaction per request. Every pushed row goes
  through the row rule (newer `updated_at` wins, equal or older is ignored
  and the stored row is sent back); a tombstone (`deleted_at` set) sets
  `deleted_at` and `updated_at` on an older stored row and keeps it, and is
  dropped when the server never had the row. The answer is every row of the
  user's with `seq > cursor` plus the stored version of every pushed row, and
  `cursor` = the highest `seq` in it. Plain JDBC batches, not Exposed, for
  speed (10 000 sets in about 3 s). An exercise row with a catalogue id is
  the user's copy and takes only `rest_seconds`.
- **`seq`:** one sequence, `sync_seq`, stamped on every insert and update of
  the eight synced tables by a trigger (`bump_sync_seq`, V2), so every REST
  write is synced without code of its own; index `(user_id, seq)` on each.
  **Every transaction that writes training data starts with
  `lockUser(userId)`** (a transaction-scoped advisory lock), and so does a
  sync: sequence values are taken in call order, not commit order, and
  without the lock a client could pull seq 11 before seq 10 commits and never
  see 10. A new write path must take the lock too.
- **Foreign keys between training-data tables are `DEFERRABLE INITIALLY
  DEFERRED`** (V2), so the order of rows in a sync request does not matter.
  `SyncStore` checks parents (and exercise ids, which are not foreign keys,
  because a catalogue row has `user_id NULL`) before commit and answers 409
  `missing_parent` naming the rows; the commit-time check is the backstop.
- **Every route is in `src/main/resources/openapi/openapi.yaml`** (OpenAPI
  3.1, hand-written, served at `/openapi.yaml` and as Swagger UI at `/docs`).
  `OpenApiCoverageTest` walks the routing tree and fails on a route missing
  from the spec or an operation the server lacks. Change the DTOs
  (`Dto.kt`, snake_case on the wire through `ApiJson`) and the spec together.
- **Errors** are thrown as `ApiException` (`badRequest`, `notFound`, …), never
  responded by hand, so they come out as `{"error": {"code", "message"}}` and
  StatusPages' handlers for Ktor's own 401/404/405/429 do not replace them.
- **The client address** every per-address limit counts (the auth rate
  limit, link claims) is `clientKey(call)` (`ClientAddress.kt`): the address
  the forwarded-header plugin leaves with `TUNG_TRUST_PROXY` (the last
  X-Forwarded-For hop, or with `TUNG_CLIENT_IP_HEADER` that one header, such
  as Cloudflare's `CF-Connecting-IP`, falling back to the connection's own
  address), an IPv6 address cut to its /64. A new per-address limit uses it.
- **Every request body is capped** (`BodyLimit.kt`, issue #149): the
  route-scoped `RequestBodyLimit` at the routing root gives 1 MiB
  (`DEFAULT_MAX_BODY_BYTES`), and `bodyLimit(max) { … }` sets another cap
  for a subtree, the nearest one winning: 64 KiB (`PUBLIC_MAX_BODY_BYTES`)
  on everything callable without a token (auth, link claim, testers, OAuth,
  the site's forms), 256 KiB for commands, 8 MiB for sync, 18 MiB for
  feedback. A Content-Length over the cap is 413 before the handler runs;
  without one the body is read only to the cap. A new route needs nothing to
  be capped; one that takes more says so with `bodyLimit`. `POST
  /oauth/token` has its own per-address rate limit, `OAUTH_TOKEN_RATE_LIMIT`
  (60 a minute: hosted MCP clients call from a few shared addresses). Its
  429 and 413, and those of `/oauth/register`, are RFC 6749-shaped
  (`slow_down`, `invalid_request`), since OAuth clients read `error`.
- **Security headers** (`SecurityHeaders.kt`, issue #157): every answer gets a
  `Content-Security-Policy` chosen by path (`contentSecurityPolicy`):
  `APP_CSP` for `/app/`, `SITE_CSP` for the site's pages and `/site/`,
  `DOCS_CSP` for Swagger UI and `API_CSP` (`default-src 'none'`) for the rest;
  plus `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy` and, when
  `TUNG_PUBLIC_URL` or the request is https, HSTS. A route that sets one of
  them itself keeps its own (the OAuth consent page's CSP), never two. The
  app shares its origin, and so its token and AI key, with every page, so
  every group is strict. **No inline script on the site** (`script-src
  'self'`; the landing page's is `site/home.js`, `SecurityHeadersTest`
  fails on one), and a new third-party script, frame or style in the web app
  goes into `APP_CSP` in the same change, or it is blocked. Swagger UI's
  unpkg path is pinned in `DOCS_CSP`; the test fails when a Ktor upgrade
  moves it.
- **Visit counting** (`Analytics.kt`, off unless `TUNG_ANALYTICS_SCRIPT_URL`
  and `TUNG_ANALYTICS_WEBSITE_ID` are set): only the landing page loads the
  operator's tracker, with `siteCsp`; never another page, above all not
  `/app/` (token and AI key). Text that depends on it is in
  `<!-- counted:begin/end -->` and `<!-- uncounted:begin/end -->` blocks.
  `AnalyticsTest`. **This does not isolate the web app:** `/` and `/app/`
  share an origin, so the tracker's script can read the app's token and AI
  key in a browser that has used it. Only point it at a tracker trusted as
  much as the server itself.
- **Tokens:** `tung_` + 32 random bytes, SHA-256 in `api_tokens`; sessions
  are tokens named `session`. A `read` token gets 403 on anything but GET.
  `api_tokens.expires_at` (V5) is null except on OAuth tokens; `authenticate`
  refuses expired ones.
- **Sign in with Google** (issue #51; `auth/IdTokens.kt`,
  `Accounts.providerUser`, V10): only with `TUNG_GOOGLE_CLIENT_ID` (comma-separated
  ids; the first is what `GET /api/v1/auth/methods` hands clients; without it
  `/auth/google` is 404 `not_configured` and nothing Google is shown). An ID
  token is verified by hand with `java.security`: RS256, Google's issuer,
  audience in the ids, `exp` with 60 s leeway, `iat`, the signature against
  the JWK of its `kid` from `ServerConfig.googleJwksUrl` (cached per
  `max-age`, else 1 h; an unknown kid refetches, at most once a minute);
  failures are 401 `invalid_google_token`, an unreachable key set 503.
  **The token is bound to this server's address** (issue #155): `POST
  /api/v1/auth/google/nonce` issues a nonce (`GoogleNonces`: random, HMAC-signed
  with a per-process key, ten minutes, single use, remembered once used), the
  client gives Google `core.sync.googleNonceClaim(origin, nonce)` (SHA-256 of
  the typed server's `scheme://host[:port]` and the nonce, `googleNonceOrigin`)
  and sends the nonce with the token, and `Accounts.verifyGoogle` requires the
  token's `nonce` claim to be the claim for the server's own `publicBaseUrl`
  (the configured `TUNG_PUBLIC_URL`, never the request's Host or X-Forwarded-Host, which a relay controls) and the nonce unused. **Without `TUNG_PUBLIC_URL` Sign in with Google is off** (a startup warning). So a
  server the user was tricked into typing, which can fetch a nonce here and
  pass it on, still gets a token for *its* address, which this server refuses.
  Both `/auth/google` and the consent page's `/oauth/google` (the nonce rides in
  the signed `state`, the claim in the button's `data-nonce`) require it; an
  older app, which sends none, must update. A self-hoster reached under another
  address than `TUNG_PUBLIC_URL` gets 401 `invalid_google_token`. Apple is not
  covered. The phone asks the nonce first (`SyncAccount.googleNonce`), never
  signs in to a server without the route, and the web renews its nonce after
  every attempt and every 8 minutes.
  **Linking rule:** by `users.google_sub`; else, only when `email_verified`,
  the user with that email gets the `google_sub`, and loses its password:
  whoever registered it may not be its owner (confirming the email by its
  link does not change that, see "Email verification"), and `evictUnverifiedHolders` (under `lockUser`, which every
  path that issues a credential also takes, re-checking its password or
  token inside it) also revokes the
  account's tokens, refresh tokens, unused OAuth codes, link codes and push
  endpoints before the Google session is made; else a new user with `password_hash NULL`. An unverified email linked to
  nothing is 401 `email_not_verified`; never link on it. A null
  `password_hash` refuses password login after the same Argon2 work as a
  wrong password (`verifyCredentials`). `POST /api/v1/auth/google` answers
  what `/login` answers (`Accounts.session`); `/me` has `has_password` and
  `google_linked`. **The consent page** renders the GIS button (its CSP and
  referrer policy widen only then); GIS posts to `POST /oauth/google`, which
  checks `g_csrf_token` (cookie = field) and the button's `state` (the
  authorization request, HMAC-signed by `GoogleConsent` with a per-process
  key, because our SameSite=Strict CSRF cookie is not sent on Google's
  cross-site POST), resolves the user the same way and renders the consent
  step with a `google_ticket` (HMAC, ten minutes, bound to the CSRF token
  and client) that `POST /oauth/authorize` takes instead of the password.
  Tests: `GoogleSignInTest` (a test RSA key and a JWK set on a JDK
  `HttpServer`; `ServerConfig.clock` exists for expiry).
- **Sign in with Apple** (`IdProvider.APPLE`, `users.apple_sub`, V15): only
  with `TUNG_APPLE_CLIENT_ID` (the web's Services ID first, then the iPhone
  app's bundle id). `POST /api/v1/auth/apple` verifies like Google
  (issuer `https://appleid.apple.com`) and links by the same rule, also an
  account already linked to the other provider (handed over, never joined
  silently). The web's button (`web/.../ui/AppleButton.kt`) is Apple JS in
  popup mode with `redirectURI` `<origin>/app/`, offered only on the server's
  own origin. Setup and the private relay's mail: `server/README.md`, "Sign
  in with Apple". Not yet: the consent page, the phone, token revocation on
  account deletion (needs a `.p8` key). `AppleSignInTest`.
- **Email verification** (`V14__email_verification.sql`, `Accounts`,
  `RequireConfirmedEmail` in `Routes.kt`, the page `GET /verify-email` in
  `SiteRoutes.kt`), only on a server that sends mail
  (`TUNG_RESEND_API_KEY`; `Accounts.verifiesEmail`): a new password
  account starts with `users.email_verified_at` null, and its welcome email
  carries a link (`email_tokens`, SHA-256 of the token, seven days). The
  link's page only shows "Confirm my email"; the press (a POST) confirms,
  because mail scanners open links by themselves. Until it is
  opened the account may sign in, read and delete itself, sign out,
  register its push endpoint and `POST /api/v1/auth/verify/resend` (three
  a day, and under the sign-in rate limit), nothing else: every
  other route, sync, commands, MCP and the OAuth consent answer 403
  `email_not_verified`, so it holds nothing on the server, and after
  `UNCONFIRMED_HOLD_MS` (a day) a new registration of the address deletes
  it. Google proves an address too, and still hands any password account it
  links to its owner (a press at the inbox proves nothing about who
  registered it). `email_verified_at` 0 is an account from before V14 or
  from a server without mail: it syncs but proves nothing (`proven()`). A
  server that stops sending mail counts every account as confirmed. Clients: core's `SyncFailure.EMAIL_NOT_VERIFIED` (the
  transports pass the error code in `SyncReply.Status`), and Settings →
  Account on the phone and the web says "Confirm your email" with "Send
  the link again". `EmailVerificationTest`, `SyncFlowTest`.
- **Password reset** (`Accounts.forgotPassword`/`resetPassword`, the
  page `/reset-password` in `SiteRoutes.kt`), only on a server that sends
  mail: `POST /api/v1/auth/password/forgot {email, language}` answers 202
  whether or not an account has the address, and mails one a link
  (`email_tokens` kind `reset`, one hour, the newest only; three mails an
  account a day and a mail budget of their own, more asks dropped). Opening the link shows a form (a GET
  changes nothing: mail scanners open links); submitting it (rate-limited
  like sign-in) sets the password under `lockUser`, spends the link, counts
  the address as confirmed, and ends every token, OAuth grant, link code
  and push endpoint of the account (`evictUnverifiedHolders`). Clients:
  "Forgot password?" under Create account on the phone and the web, for the
  address typed above. `PasswordResetTest`, `SyncFlowTest`.
- **Admins** (`Admin.kt`): the accounts whose email is in
  `TUNG_ADMIN_EMAILS` (`Admins`, the one place that decides it; a `read`
  token is refused, 403 `insufficient_scope`). The address must be proven
  (linked to Google, or confirmed by its link); on a server without Google
  an account from before verification (0) counts too. `/me` says `is_admin`;
  `GET /api/v1/admin/users` lists every account with how it signs in, when
  it was last seen, its working tokens and its finished workouts, never
  training content. The web app's Settings → Server admin shows it
  (`web/.../ui/AdminScreen.kt`). `DELETE /api/v1/admin/users/{id} {email}`
  (`Accounts.deleteAccountAsAdmin`) deletes someone else's account the way
  `DELETE /me` deletes one's own: only from an admin's sign-in session
  (403 `session_required`), the account's email typed to confirm (400
  `email_mismatch`), and never an admin's account, the caller's own
  included (409 `cannot_delete_admin`); Server admin has "Delete…" on every
  other row. The web's page is three tabs by hash (`#/settings/admin/feedback`, `/users`, `/testers`, `web/.../admin/AdminLists.kt`: filters, search, sort, and ticked rows resolved, reopened or deleted together, one request each through the per-item routes, an admin's row never tickable and skipped by `WebAdmin.deleteUsers` too; many accounts are confirmed by typing their number). `AdminTest`, `AdminListsTest`.
- **Play test sign-ups** (`routes/TesterRoutes.kt`, `V12__tester_signups.sql`),
  only with `TUNG_TESTER_SIGNUPS=true` (tung.xuper.fun; a self-hosted server
  runs no Play test, so off by default: every route 404 `not_configured`).
  Since the app is public on Google Play (2026-11-15) the landing page has no
  sign-up form and links to the store instead; the API stays for a later
  test. `POST /api/v1/testers {email, consent,
  language, website}` (public, under the auth rate limit; no consent is 400
  `consent_required`; `website` is a honeypot people never see, answered
  like anyone and stored as nothing; the answer is the same for a new and a
  known address, so nobody learns who signed up; at most
  `MAX_TESTER_SIGNUPS`, then 503 `list_full`). Only an admin may
  `GET /api/v1/testers` (to copy into the Play Console) and
  `DELETE /api/v1/testers/{email}` (once invited); anyone else gets 403
  `not_admin`. The table holds the address, when and the page's language,
  nothing else, linked to no account. With `TUNG_TESTER_GROUP_URL` (the
  Google group the Play Console's closed test lists as testers) the sign-up
  email gives the way in at once:
  join the group, then Play's opt-in page (`PLAY_OPT_IN_URL` in
  `TesterRoutes.kt`); unset, it says an invitation comes later.
  `TesterSignupTest`, `WelcomeMailTest`.
- **Feedback** (`Feedback.kt`, `V13__feedback.sql`): any signed-in user
  (a write token) sends `POST /api/v1/feedback {kind: bug|idea, message,
  platform: android|wear|web|ios, app_version, images}`, up to
  `MAX_FEEDBACK_IMAGES` (3) screenshots as base64 or data URLs, each at most
  4 MB decoded and a PNG, JPEG or WebP by its own bytes (`imageType`), stored
  as `bytea` in `feedback_images` (with its `size`); at most
  `MAX_FEEDBACK_PER_DAY` (20) and `MAX_FEEDBACK_BYTES_PER_DAY` (30 MB) per
  user and day (429 `too_much_feedback`, checked under `lockUser`, and once
  before the body is read), the same per client address (`clientKey`)
  whatever the account (`MAX_FEEDBACK_PER_ADDRESS_PER_DAY`,
  `MAX_FEEDBACK_BYTES_PER_ADDRESS_PER_DAY`, issue #150: accounts are free;
  `AddressBudget`, in memory like the rate limits, so the address is never
  stored and a restart starts the day over), `MAX_FEEDBACK_ROWS` and
  `MAX_FEEDBACK_STORED_BYTES` (2 GB) in all (503 `feedback_full`; a log
  warning once each passes half, `HalfwayAlarm`). The body
  is read only up to 18 MB whether or not it has a Content-Length (413), and
  at most four at once. The admins list it (`GET
  /api/v1/admin/feedback`, newest first with the open count), fetch a
  screenshot (`…/{id}/images/{imageId}`, `nosniff`), mark it resolved or
  open (`PATCH {resolved}`) and delete it (over MCP too, all but delete:
  see "MCP"); the rows go with the account
  (`ON DELETE CASCADE`). Clients: the phone's Settings → Feedback, the web's
  Settings → Send feedback (paste with Ctrl+V or pick, scaled in a canvas
  over 1.5 MB or 2000 px, `web/.../feedback/WebFeedback.kt`), and the web's
  Server admin lists it, fetching a row's screenshots as object URLs only
  on "Show screenshots" (`ui/AdminFeedback.kt`). The privacy page says so. `FeedbackTest`,
  `WebFeedbackTest`, `FeedbackFlowTest`.
- **Sessions** (issue #147, `Accounts.kt`): sign-in sessions and watch
  tokens stop working 180 days after their last use (a plain 401, which
  every client already reads as signed out). `POST /api/v1/auth/logout/others`
  revokes every other token of the account (other phones, watches, the web,
  API tokens, OAuth grants) and the other devices' push endpoints, keeping
  the caller's by its `X-Tung-Device`, and answers `{revoked_tokens}`.
  `POST /api/v1/auth/password {current_password, new_password}` changes the
  password (8 to 1024 characters, else 400 `weak_password`) and then signs
  the other devices out the same way, 204; a wrong current password is 403
  `wrong_password`, deliberately not 401, so no client signs itself out over
  a typo, and an account without a password is 409 `no_password`. Both take
  only a sign-in session (403 `session_required`), the password change under
  the sign-in rate limit. `SessionsTest`.
- **Account deletion** (`Accounts.deleteAccount`, `DELETE /api/v1/me {email}`;
  Google Play requires it in the app and on the web): one transaction under
  `lockUser` deletes the `users` row, and `ON DELETE CASCADE` takes every
  table of the user's (training data, tokens, link codes, push endpoints,
  OAuth codes and refresh tokens, feedback and its images); a table added
  later must cascade too. Only a token named `session` (a sign-in from an app
  or the web) may, any other is 403 `session_required`, so an API, watch or
  MCP token can never delete an account (`POST /tokens` refuses the names
  the server keeps, `session`, `watch` and `mcp:…`, as 400 `reserved_name`,
  so no token can mint itself a session), and the body repeats the account's
  email (no case, trimmed; another is 400 `email_mismatch`). Clients: the
  phone's Settings → Account → "Delete account…" (`SyncAccount.deleteAccount`:
  then signed out like Sign out but with no logout, the push registration
  forgotten here, local data kept),
  the web's Settings (`WebContainer.deleteAccount`, the log kept in the
  browser), and `/delete-account` on the site (`site/delete-account.html`,
  the link Play's Data safety asks for: the steps, the email way, what goes
  and what stays). `DeleteAccountTest`, `DeleteAccountFlowTest`,
  `WebAuthDeleteTest`.
- **Welcome emails** (`Mail.kt`, only with `TUNG_RESEND_API_KEY`, which
  needs `TUNG_MAIL_FROM` and `TUNG_PUBLIC_URL`): `WelcomeMail` sends one
  plain-text email per new account (`Accounts.register`, and `googleUser`
  when it creates the user, on `/auth/google` and the consent page alike)
  and one per new test sign-up (`Testers.signUp`, only when the insert added
  the address; the answer stays the same), in `en` or `sv` from the
  request's optional `language` (the phone's `SyncClient` sends the
  locale's, the web its strings').
  `ResendMailer` is the one `Mailer` (`POST /emails`, ten seconds, no
  redirects); it runs on the application's scope after the commit, and a
  failure is logged without the address (Resend's status and error name
  only) and never fails the request. At most `MAX_WELCOME_MAILS_PER_DAY`
  (200) a UTC day, in memory: registration is open and takes any address, so
  the ceiling keeps the sender's reputation. The consent page passes the
  browser's `Accept-Language`.
  On a server that runs the Play test (`TUNG_TESTER_SIGNUPS`) the account
  welcome also says the address is invited to the test, and the web's
  Server admin has "Copy every address for Play" (`playAddresses`: the
  sign-ups, then every account, each once).
  `ServerConfig.mailer` is the seam tests replace (`WelcomeMailTest`). The
  privacy page names Resend as the processor.
- **Link codes** (`routes/LinkRoutes.kt`, `link_codes` in V4): `POST
  /api/v1/link/start` (write token) gives a six-digit code valid ten minutes,
  unique among unexpired codes; `POST /api/v1/link/claim {code}` (no auth)
  claims it once and answers a new `write` token named `watch` and the user,
  else 404 `invalid_code`. 5 codes a minute per user, 10 claims a minute per
  address, and at most `LINK_CLAIM_FAILURES_PER_TTL` (50) failed claims from
  all clients together per ten minutes, after which every claim is 429 until
  the window moves on (many addresses must not add up to guessing a
  six-digit code; the watch's keypad fixes the length). Counted in that file
  rather than by the RateLimit plugin.
- **The server-side command handler** (`command/ServerCommandHandler.kt`,
  built per user by `CommandService`) is core's `CommandExecutor` over
  `command/ExposedCommandStore` (see "Commands", "One rule, in core"):
  **one transaction** per command starting with `lockUser`, names resolved
  by core over `ServerExerciseResolver` (catalogue rows shadowed by the
  user's own, `core.json`'s names in every language, the extended catalogue
  from `/catalog/extended.json`), the rules over `ExposedCommandTx` (its
  pre-fill reads `lastSessionIn`, i.e. `/last`'s query, and its `setRest`
  makes the user's copy of a catalogue exercise through
  `copyCatalogueExercise`, shared with `PATCH /exercises/{id}`), workouts
  started by `agent`; the handler itself only caps names for the REST API
  (`MAX_COMMAND_NAME`) before anything runs and wakes the user's other
  devices after a commit. Its own changes stamp `GREATEST(now, updated_at + 1)`;
  deletes are tombstones. It answers `Rejected` for ids that do not exist,
  as the app does.
  **Every REST command (`POST /api/v1/commands/{name}`, `routes/CommandRoutes.kt`)
  and every MCP tool that changes data goes through it**; do not write
  training data from a route or a tool any other way. The JSON of each
  command, its JSON Schema and the result's JSON are core's `CommandWire`
  (`core/command/CommandWire.kt`), one table for all three.
- **OAuth 2.1** (`oauth/`, `routes/OAuthRoutes.kt`, `V5__oauth.sql`): the
  server is its own authorization server for MCP clients. Tables
  `oauth_clients` (dynamic registration, redirect URIs as a JSON array,
  matched exactly), `oauth_codes` (SHA-256 of the code, bound to client,
  redirect URI, user, scope and the S256 challenge; five minutes, single use;
  a reused code revokes the token it gave) and `oauth_refresh_tokens`
  (SHA-256, rotating, `replaced_by`; a rotated one presented again revokes
  the grant). **An access token is an `api_tokens` row** named
  `mcp:<client name>`, scope `write` for `read write` and `read` for `read`,
  `expires_at` 30 days ahead; a refresh gives the same row a new hash and 30
  more days. Revoking that row ends the grant (refresh checks it). The issuer
  is `TUNG_PUBLIC_URL`, else the request's own host (`publicBaseUrl`). OAuth
  errors are `OAuthException` (RFC 6749 shape), handled in `Errors.kt`.
  **Unused clients expire** (V8, issue #42): `oauth_clients.last_used_at` is
  stamped (`OAuthStore.markUsed`) on every `/oauth/authorize` call naming the
  client and every `/oauth/token` call it authenticates; a coroutine on the
  application scope (`Application.module`, cancelled at `ApplicationStopping`)
  runs `sweepUnusedClients` at start and every 24 h. It deletes clients whose
  `COALESCE(last_used_at, created_at)` is over 90 days old and that have no
  live grant: no unrevoked `api_tokens` row that is unexpired or has a
  working refresh token, found through `oauth_refresh_tokens` (which names
  both the client and the token row; `mcp:<client name>` is not unique).
  Codes and refresh tokens cascade; the expired API tokens stay in the
  user's list. `sweepUnusedClients(now)` takes the time, so a test ages a
  client by passing a later `now` (`OAuthClientExpiryTest`).
- **MCP** (`mcp/`, `routes/McpRoutes.kt`): the official Kotlin SDK 0.5.0 for
  the protocol types and `Server` (0.6+ needs Ktor 3.2 and Kotlin 2.2; its
  Ktor engines are excluded), with streamable HTTP implemented here: one SDK
  `Server` and one `ExchangeTransport` for all requests, because the SDK
  handles a message inline, so `McpExchange` in the coroutine context carries
  the request's principal in and the responses out. Sessions
  (`Mcp-Session-Id`) are in memory with a 24 h idle TTL; GET is 405. The
  initialize handler is ours, to negotiate the protocol version. Tools: one
  per `CommandNames` entry (descriptions in `McpDescriptions`, which a test
  keeps complete; the commands table and the name enum of
  `/api/v1/commands/{name}` in `openapi.yaml` list the same names) plus the
  read tools in `McpReads` and the admins' feedback tools (`feedback`,
  `feedback_screenshot`, `resolve_feedback`: `FeedbackStore`'s list, image
  and resolve, so `Admins.require` refuses exactly as the REST routes do;
  listed to everyone, since the SDK has one tool list; no delete, which
  stays in the web's Server admin; `McpAdminTest`); a read token gets a
  tool error from a command tool and from an admin tool. `Admins` and
  `FeedbackStore` are built once in `Application.module` and handed to
  both `apiRoutes` and `TungMcp`.
- **Tests** (`./gradlew :server:test --no-daemon`) use a real Postgres from
  Testcontainers, so they need Docker; `./gradlew test` includes them.
  `server/build.gradle.kts` sets `api.version=1.44` for docker-java, because
  Docker Engine 29 rejects the older API version Testcontainers 1.20 asks for.
  Each test registers its own users instead of cleaning the database.

