# Tung on Coolify: runbook

How tung.xuper.fun is set up: tung-server on a self-hosted Coolify, published
through a Cloudflare Tunnel. See `docs/architecture.md`, step 9, for where it
goes next.

This repository is public, so this file holds no addresses, resource ids,
backup locations or names of secrets of the instance. The owner keeps those
outside the repository; ask for them when a step needs one.

## Target layout

| Resource | Name in Coolify | Notes |
|---|---|---|
| Project | `tung` | environment `production` |
| Database | `tung-postgres` | `postgres:17-alpine`, Coolify-managed, named volume, **not** public |
| Application | `tung-server` | Dockerfile build pack from the public repo `kanylbullen/tung`, `server/Dockerfile`, port 8080, health check `/healthz` |
| Public hostname | `tung.xuper.fun` | Cloudflare DNS → Cloudflare Tunnel → `tung-server:8080` on Coolify's Docker network |
| Backups | nightly `pg_dump` to S3-compatible storage at another site | Coolify's scheduled database backup to an S3 target |

## Environment variables

Set on `tung-server`; the values live only in Coolify.

```
DATABASE_URL=jdbc:postgresql://<database host>:5432/tung
DATABASE_USER=tung
DATABASE_PASSWORD=<generated>
PORT=8080
TUNG_PUBLIC_URL=https://tung.xuper.fun        # must be the exact URL clients use: it is the OAuth issuer
TUNG_TRUST_PROXY=true                         # behind a proxy and a tunnel: rate limits see the client
TUNG_CLIENT_IP_HEADER=CF-Connecting-IP        # the client is Cloudflare's header, not X-Forwarded-For's last hop (cloudflared); only while the origin is reachable through Cloudflare alone
TUNG_PUSH_ALLOW_PRIVATE=false                 # public instance: never POST to internal addresses
TUNG_FCM_SERVICE_ACCOUNT_JSON=                # FCM push; empty = off
TUNG_APNS_KEY=                                # iPhone push: the .p8 (path or contents), with TUNG_APNS_KEY_ID and TUNG_APNS_TEAM_ID; empty = off
TUNG_GOOGLE_CLIENT_ID=                        # Sign in with Google: the web client id (server/README.md); empty = off
TUNG_ANALYTICS_SCRIPT_URL=                    # visit counting on the landing page: the tracker's https URL; empty = off
TUNG_ANALYTICS_WEBSITE_ID=                    # the site's id in that tracker; set both or neither
```

`server/README.md` lists every variable.

## Setting it up

1. Create the project, the database and the application as in the table, set
   the variables and deploy.
2. Publish it through a Cloudflare Tunnel: a public hostname route to
   `tung-server:8080`, and the DNS record Cloudflare creates for the tunnel.
   No port forward. Changing the hostname later invalidates every connected
   assistant's authorization (tokens survive, consents must be redone).
3. Add an S3 storage in Coolify and schedule a nightly database backup to it.
4. For push, put a Firebase service account on the server and the matching
   `google-services.json` in `app/` and `wear/` (git-ignored; CI reads it from
   the repository secret `GOOGLE_SERVICES_JSON`).
5. Rehearse a restore: fetch the latest dump from the bucket, restore it with
   `pg_restore --no-owner` into a scratch `postgres:17-alpine`, and compare the
   counts and the schema version with the live server.

## Verification

```sh
curl -s https://tung.xuper.fun/healthz                       # {"status":"ok"}
curl -s https://tung.xuper.fun/.well-known/oauth-authorization-server | jq .issuer   # "https://tung.xuper.fun"
curl -s -o /dev/null -w '%{http_code}\n' -X POST https://tung.xuper.fun/mcp   # 401 with WWW-Authenticate
```

`scripts/smoke-server.sh` checks more, read-only. For MCP end to end:
`claude mcp add --transport http tung https://tung.xuper.fun/mcp`, `/mcp` →
Authenticate, sign in, ask "what did I bench last time". Cloudflare answers 403
to python-urllib's default `User-Agent`; real clients and curl are fine.

## Rollback

Deploy an earlier commit of `main` in Coolify, and restore the database from
the nightly backup if a migration has to be undone.
