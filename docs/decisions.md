# Decisions

Lasting decisions about how the project is built and run, newest first. Say
what was decided and why, in a few lines. Product and architecture choices
made earlier are recorded in `architecture.md` and `manual/`.

## 2026-12-27: One shared context for every coding agent

Claude Code, Antigravity and OpenCode are all used on this repository.
`AGENTS.md` is the single entry point, `CLAUDE.md` only imports it, and the
former long `CLAUDE.md` is split by subject into `docs/manual/`, read when an
area is touched. It was 238 kB, far past Antigravity's 24,000-byte limit per
instruction file. Skills live in `.agents/skills/` with a copy in
`.claude/skills/`, because symlinks are unreliable on Windows; CI checks that
the two are equal.
