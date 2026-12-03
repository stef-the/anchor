#!/usr/bin/env bash
# claude/scripts/end-session.sh — tear down the current session's worktree.
#
# Usage: claude/scripts/end-session.sh [--force] [--keep-sentinel]
#
# Must be run from inside a session worktree (path matches
# .*/.worktrees/session-<key> where <key> = <hash>-<slug>[-N]).
#
# Exit codes:
#   0 - success
#   2 - unknown argument
#   3 - not run from inside a registered session worktree
#   4 - dirty working tree (use --force to override)
#   5 - push failed, OR origin/$SESSION_BASE_BRANCH ref missing locally
#       (resolve upstream or run 'git fetch origin $SESSION_BASE_BRANCH',
#       then re-run; --force does NOT bypass)
#   (worktree removal failure is a warning, not an error: manual command is printed)
#
# See claude/SESSION_MANAGEMENT.md.
set -eu
set -o pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/session-lib.sh"

FORCE=""
KEEP_SENTINEL=""
for arg in "$@"; do
  case "$arg" in
    --force)          FORCE=1 ;;
    --keep-sentinel)  KEEP_SENTINEL=1 ;;
    *) echo "unknown arg: $arg" >&2; exit 2 ;;
  esac
done

# Step 1: detect session key from cwd via shared helper.
key="$(key_from_worktree_path "$PWD")"
if [[ -z "$key" ]]; then
  echo "ERROR: end-session.sh must be run from inside a session worktree" >&2
  echo "       (path matching .worktrees/session-<hash>-<slug>[-N])" >&2
  echo "       cwd=$PWD" >&2
  exit 3
fi
# Reconstruct the worktree path for git worktree remove.
worktree_path="$PWD"
while [[ "$(basename "$worktree_path")" != "session-$key" ]]; do
  parent="$(dirname "$worktree_path")"
  [[ "$parent" == "$worktree_path" ]] && break
  worktree_path="$parent"
done

# Step 1b: verify the directory is actually registered as a git worktree.
# Canonicalize before comparison (macOS /var vs /private/var symlink skew;
# Git Bash drive-letter vs MSYS path skew).
worktree_path_canonical="$(cd "$worktree_path" 2>/dev/null && pwd -P)"
registered=""
if [[ -n "$worktree_path_canonical" ]]; then
  while IFS= read -r wt; do
    wt_canonical="$(cd "$wt" 2>/dev/null && pwd -P)" || continue
    if [[ "$wt_canonical" == "$worktree_path_canonical" ]]; then
      registered=1
      break
    fi
  done < <(git worktree list --porcelain | awk '/^worktree / { print $2 }')
fi
if [[ -z "$registered" ]]; then
  echo "ERROR: $worktree_path matches the session-worktree pattern but is not" >&2
  echo "       registered as a git worktree. Refusing to push/delete against" >&2
  echo "       the wrong tree. If this is stale state, remove the directory" >&2
  echo "       manually; if it is a real worktree on another repo, cd there" >&2
  echo "       before running end-session.sh." >&2
  exit 3
fi
worktree_path="$worktree_path_canonical"

# Step 2: cleanliness gate.
if [[ -z "$FORCE" ]]; then
  status="$(git status --porcelain)"
  if [[ -n "$status" ]]; then
    echo "ERROR: worktree is dirty. Commit, stash, or re-run with --force:" >&2
    echo "$status" >&2
    exit 4
  fi
fi

# Step 3: push if ahead of origin/$SESSION_BASE_BRANCH.
branch="$(git rev-parse --abbrev-ref HEAD)"
if ! git rev-parse --verify --quiet "origin/$SESSION_BASE_BRANCH" >/dev/null; then
  echo "ERROR: origin/$SESSION_BASE_BRANCH ref is missing locally. Run 'git fetch origin $SESSION_BASE_BRANCH' and retry." >&2
  echo "       Aborting before worktree removal to avoid losing unpushed work." >&2
  exit 5
fi
ahead_count="$(git rev-list --count "origin/$SESSION_BASE_BRANCH..$branch")"
if [[ "$ahead_count" -gt 0 ]] && reason="$(push_skip_reason "$branch")"; then
  echo "Skipping push: $reason."
elif [[ "$ahead_count" -gt 0 ]]; then
  if ! git push -u origin "$branch"; then
    echo "ERROR: push failed. Resolve upstream + rerun. --force does NOT bypass push failure." >&2
    exit 5
  fi
fi

# Step 4: cd to main repo dir.
repo_root="$(main_repo_dir)"
cd "$repo_root"

# Step 5: remove the worktree. Failure (Windows 'Permission denied' / 'device
# busy' from a process holding the dir) is non-fatal: warn, still drop the sentinel.
rm_args=("$worktree_path"); [[ -n "$FORCE" ]] && rm_args=(--force "$worktree_path")
if ! git worktree remove "${rm_args[@]}"; then
  echo "WARNING: could not remove worktree (in use / permission denied / dirty?)." >&2
  echo "         Close anything using it, then: git worktree remove --force \"$worktree_path\"" >&2
fi

# Step 6: remove sentinel unless kept.
if [[ -z "$KEEP_SENTINEL" ]]; then
  rm -f "$(sentinel_path "$key")"
fi

echo "Session $key ended. Branch $branch pushed unless already merged/deleted."
