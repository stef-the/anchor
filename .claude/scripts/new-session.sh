#!/usr/bin/env bash
# claude/scripts/new-session.sh — create a session worktree + branch + sentinel.
#
# Usage: claude/scripts/new-session.sh <slug> [intent-string] [issue-number]
#
# Forks from $SESSION_BASE_BRANCH (default "main" — export
# SESSION_BASE_BRANCH=dev if this repo's integration branch is called dev,
# per its own CONTRIBUTING.md). See claude/SESSION_MANAGEMENT.md.
#
# With an issue-number, claims it (claim-issue.sh) before creating
# anything — fails loudly and creates no worktree if another session
# already claimed that issue, instead of two sessions working it.
set -eu
set -o pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/session-lib.sh"

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <slug> [intent] [issue-number]" >&2
  exit 2
fi
raw_slug="$1"
intent="${2:-$raw_slug}"
issue_number="${3:-}"

slug="$(normalize_slug "$raw_slug")"
if [[ -z "$slug" ]]; then
  echo "ERROR: slug is empty after normalization (input='$raw_slug')" >&2
  exit 2
fi

if [[ -n "$issue_number" ]]; then
  "$SCRIPT_DIR/claim-issue.sh" "$issue_number"
fi

hash="$(derive_hash)"
repo_root="$(main_repo_dir)"
cd "$repo_root"

# Fetch origin/$SESSION_BASE_BRANCH; tolerate failure (may be offline).
if ! git fetch origin "$SESSION_BASE_BRANCH" --quiet 2>/tmp/fetch-err.$$; then
  echo "WARNING: git fetch origin $SESSION_BASE_BRANCH failed — proceeding against local origin/$SESSION_BASE_BRANCH." >&2
  cat /tmp/fetch-err.$$ >&2 2>/dev/null || true
fi
rm -f /tmp/fetch-err.$$

# Find a free branch name with -2/-3 suffix if needed (max 10 attempts).
key="${hash}-${slug}"
branch="session/${key}"
worktree=".worktrees/session-${key}"
if git rev-parse --verify "$branch" >/dev/null 2>&1; then
  found=""
  for i in 2 3 4 5 6 7 8 9 10; do
    candidate_key="${hash}-${slug}-${i}"
    candidate_branch="session/${candidate_key}"
    candidate_worktree=".worktrees/session-${candidate_key}"
    if ! git rev-parse --verify "$candidate_branch" >/dev/null 2>&1; then
      key="$candidate_key"
      branch="$candidate_branch"
      worktree="$candidate_worktree"
      found=1
      break
    fi
  done
  if [[ -z "$found" ]]; then
    echo "ERROR: could not find a free branch name in 10 attempts for slug '$slug' (hash $hash)" >&2
    echo "       Run 'git branch --list \"session/${hash}-${slug}*\"' to see the collisions." >&2
    exit 3
  fi
fi

# Create the worktree off origin/$SESSION_BASE_BRANCH.
if ! git worktree add -b "$branch" "$worktree" "origin/$SESSION_BASE_BRANCH"; then
  echo "ERROR: git worktree add failed" >&2
  exit 4
fi

# Write the sentinel. Abort the whole script on failure — sentinel is a
# precondition for discoverability.
if ! sentinel_write "$key" "$branch" "$worktree" "$intent"; then
  echo "ERROR: failed to write sentinel at $(sentinel_path "$key")" >&2
  echo "       Worktree was created but without a sentinel — run claude/scripts/end-session.sh" >&2
  echo "       from $worktree to clean up, or continue without sentinel." >&2
  exit 5
fi

cat <<EOF
Created worktree: $worktree
Branch:           $branch (off origin/$SESSION_BASE_BRANCH)
Sentinel:         .claude/sessions/${key}.json

cd $worktree
EOF
