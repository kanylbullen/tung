---
name: review
description: Review a pull request before it is merged, and pick the review and model by risk. Use when asked to review a PR or before proposing a merge.
---

# Review a pull request

1. Read the whole diff, then the manual files for the areas it touches
   (`AGENTS.md` has the table) and `docs/manual/traps.md`.
2. Pick by risk:
   - Small and low risk (docs, comments, tests, config without secrets): one
     code review with a light model.
   - Code changes: a code review, with a stronger model the larger the change.
   - Auth, secrets, cryptography, deploy or production scripts, signing: also
     a security review, with the strongest model.
   - Sync, a migration or user data: review it yourself as well; the automated
     fleet is not enough.
3. Use the review command your tool has (Claude Code: `/code-review`,
   `/security-review`; Antigravity: `/agy-review` if it is set up).
4. The GitHub Actions fleet reviews open PRs by itself. To run it now:
   `gh workflow run pr-review-fleet.yml -R kanylbullen/tung -f pr=<n> -f force=true`.
   A scheduled or default run uses the fleet from `main`, so changes a PR
   makes to the fleet are only tried by dispatching from its branch.
5. Report the findings with `file:line`, and which review and model ran.
   Do not merge unless the owner has said so.
