#!/usr/bin/env bash
# Checks that every coding agent gets the same context (AGENTS.md, "Keeping this
# current"). --sync first copies .agents/skills/ to .claude/skills/.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ "${1:-}" = "--sync" ]; then
  rm -rf .claude/skills
  mkdir -p .claude
  cp -R .agents/skills .claude/skills
fi

status=0
fail() { echo "agent context: $*" >&2; status=1; }

size=$(wc -c < AGENTS.md)
[ "$size" -le 24000 ] || fail "AGENTS.md is $size bytes; Antigravity cuts it off at 24000"
grep -qx '@AGENTS.md' CLAUDE.md || fail "CLAUDE.md no longer imports @AGENTS.md"
diff -r --strip-trailing-cr .agents/skills .claude/skills >/dev/null \
  || fail ".claude/skills differs from .agents/skills; edit the latter and run $0 --sync"
for f in docs/manual/*.md; do
  grep -qF "\`${f##*/}\`" AGENTS.md || fail "$f is missing from the table in AGENTS.md"
done
exit $status
