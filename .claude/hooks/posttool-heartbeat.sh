#!/usr/bin/env bash
# claude/hooks/posttool-heartbeat.sh
#
# Invoked after Bash/Edit/Write tool completion. Best-effort update of the
# current session's sentinel heartbeat. Silent on any error.
#
# Matcher (in claude/settings.json): "Bash|Edit|Write".
# Exit code is always 0 — heartbeat is best-effort; never blocks a tool.
#
# See claude/SESSION_MANAGEMENT.md.
set +e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

# Source the shared lib. Worktrees share the .claude/scripts/ dir via the
# checked-out tree, so this path resolves from any worktree too. (Note the
# dot: once deployed, this whole kit lives under .claude/, not claude/ —
# see claude/SESSION_MANAGEMENT.md's "Adopting this" section for why
# scaffolding's own copy is stored undotted.)
source "$REPO_ROOT/.claude/scripts/session-lib.sh" 2>/dev/null || exit 0

# Extract session key from cwd via shared helper. Matches the full
# <hash>-<slug>[-N] key, not just the hash.
key="$(key_from_worktree_path "$PWD")"
[[ -z "$key" ]] && exit 0   # not in a session worktree; nothing to do

now="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
sentinel_update_field "$key" "last_heartbeat" "$now" 2>/dev/null || true
exit 0
