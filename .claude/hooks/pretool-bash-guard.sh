#!/usr/bin/env bash
# claude/hooks/pretool-bash-guard.sh
#
# Invoked by Claude Code before Bash tool runs. Reads hook JSON from stdin.
# Emits a warning to stderr (exit 1 — non-blocking) if the command is
# `git checkout <non-base-branch>` AND cwd is the main repo dir.
#
# Exit codes (per Claude Code hook semantics):
#   0 = silent (stdout goes to debug log, not visible to operator)
#   1 = stderr surfaces in transcript, tool still runs (non-blocking warn)
#   2 = BLOCKS the tool — deliberately NOT used here
#
# See claude/SESSION_MANAGEMENT.md.
set +e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# Pulls in SESSION_BASE_BRANCH (default "main", override per-repo).
source "$SCRIPT_DIR/../scripts/session-lib.sh" 2>/dev/null || SESSION_BASE_BRANCH="${SESSION_BASE_BRANCH:-main}"

# Read stdin JSON. Extract tool_input.command.
command="$(node -e '
  let data = "";
  process.stdin.on("data", c => data += c);
  process.stdin.on("end", () => {
    try {
      const d = JSON.parse(data);
      process.stdout.write(String(d?.tool_input?.command || ""));
    } catch { /* silent */ }
  });
' 2>/dev/null)"

[[ -z "$command" ]] && exit 0

# Only react to git checkout commands.
echo "$command" | grep -qE '(^|[;&|]|\s)git\s+checkout\s' || exit 0

# "Main repo dir" detection: treat $PWD as the main repo dir iff it does
# NOT contain the path segment .worktrees/ anywhere — simpler than
# comparing against the git toplevel, and portable across moves of the repo.
case "$PWD" in
  *.worktrees/*) exit 0 ;;
esac

# "Target is not the base branch" detection. Parse the git checkout args.
# Ignore path-restore form (`-- <path>`) and `git checkout <base>`.
ref="$(echo "$command" | sed -nE 's/.*git([[:space:]]+-c[[:space:]]+[^[:space:]]+)*[[:space:]]+checkout[[:space:]]+(-[bB][[:space:]]+)?([^[:space:]-][^[:space:]]*).*/\3/p' | head -1)"
[[ -z "$ref" ]] && exit 0                        # path-restore form or unparseable
[[ "$ref" == "$SESSION_BASE_BRANCH" ]] && exit 0 # legitimate
[[ "$ref" == "HEAD" || "$ref" == "FETCH_HEAD" || "$ref" == "ORIG_HEAD" ]] && exit 0
[[ "$ref" =~ ^[0-9a-f]{7,40}$ ]] && exit 0       # raw SHA inspection

cat >&2 <<WARN
WARNING: git checkout $ref in the main repo dir may clobber another
         session's working tree. Start a new session with:
             .claude/scripts/new-session.sh <slug> "<intent>"
         (If this is intentional — e.g. inspecting history — ignore this warning.)
WARN
exit 1
