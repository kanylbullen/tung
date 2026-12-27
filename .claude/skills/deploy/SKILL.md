---
name: deploy
description: Deploy tung-server (which also serves the web app and the site) and verify production. Use when the owner asks to deploy or to check production.
---

# Deploy the server

Read `deploy/coolify.md` and `server/README.md` first. Only deploy when the
owner asked for it.

1. Check that `main` is green and holds what should go out. The image is built
   by `.github/workflows/server-image.yml`.
2. Look for migrations (`server/src/main/resources/db/migration/`) and new
   environment variables since the last deploy, and say so before deploying.
3. Deploy in Coolify. `deploy/coolify.md` is the setup runbook and has no
   redeploy steps, so if you do not know how production is updated, or which
   build it runs, ask the owner. Server before the app or web app when clients
   send something new.
4. Verify: `scripts/smoke-server.sh` (read-only, defaults to production), or
   `gh workflow run prod-smoke.yml -R kanylbullen/tung`.
5. Report what was deployed and the smoke result. If it fails, say what failed
   and stop; do not roll back data on your own.
