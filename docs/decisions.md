# Decisions

Lasting decisions about how the project is built and run, newest first. Say
what was decided and why, in a few lines. Product and architecture choices
made earlier are recorded in `architecture.md` and `manual/`.

## 2026-12-27: End-to-end encryption without MCP

Optional encryption of training data is turned on per account, with a generated
recovery key. Encrypted accounts have no MCP, training-data API or server
export; a local MCP bridge is not built until someone misses it. This replaces
"Private mode" in `architecture.md`. The plan is `e2ee-plan.md`; it is built as
six concentrated pull requests, each reviewed by an independent model with a
security review for crypto, server and keys.

## 2026-12-27: One shared context for every coding agent

Claude Code, Antigravity and OpenCode are all used on this repository.
`AGENTS.md` is the single entry point, `CLAUDE.md` only imports it, and the
former long `CLAUDE.md` is split by subject into `docs/manual/`, read when an
area is touched. It was 238 kB, far past Antigravity's 24,000-byte limit per
instruction file. Skills live in `.agents/skills/` with a copy in
`.claude/skills/`, because symlinks are unreliable on Windows; CI checks that
the two are equal.
