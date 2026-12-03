#!/usr/bin/env bash
# claude/hooks/session-start.sh
#
# Invoked by Claude Code on session start. Stdout (on exit 0) becomes
# initial context. Prints active sibling sessions so the session knows
# what else is in flight.
#
# See claude/SESSION_MANAGEMENT.md.
set +e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

# Non-blocking: if list-sessions fails for any reason, silently no-op.
# Note the dot: once deployed this lives under .claude/, not claude/ — see
# claude/SESSION_MANAGEMENT.md.
bash "$REPO_ROOT/.claude/scripts/list-sessions.sh" 2>/dev/null
exit 0
