---
name: release
description: Build and upload a Google Play release of the phone and watch apps. Use when the owner asks for a release, a Play upload or a test track build.
---

# Release to Google Play

Read `deploy/play.md` first; it is the source of truth. A release publishes to
users and cannot be taken back, so only do it when the owner asked for this
release, and confirm the track with them.

1. Run it from the tip of `main` with a clean tree, on a machine that has the
   release key and the Play service account key. Never copy either into the
   checkout or print them.
2. For production, write "What's new" as `<language>.txt` files (`en-GB.txt`,
   `sv-SE.txt`, at most 500 characters each) in a directory outside the repo.
3. The key inputs are the environment variables `TUNG_KEYSTORE`,
   `TUNG_KEYSTORE_PASSWORD`, `TUNG_KEY_ALIAS` and `TUNG_KEY_PASSWORD`.
4. `scripts/release.sh` builds and checks the bundles.
   `scripts/release.sh --upload <track> --notes <dir>` also uploads them.
5. Report the version code, the track and what Play answered.

If the server changed too (a new synced value or enum), deploy the server
before or together with the app: see the `deploy` skill.

The iPhone app is not covered by this script; see `iosApp/README.md`.
