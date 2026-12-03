#!/usr/bin/env bash
# claude/scripts/session-lib.sh — shared helpers for session scripts and hooks.
# Sourced, not executed. All functions are side-effect-free except those
# named with a `write`/`remove` verb.
#
# Shared helpers for the session scripts (see docs/agents/SESSION_MANAGEMENT.md).
# Only SESSION_BASE_BRANCH below is repo-specific.

# The integration branch sessions fork from and merge back into. Override
# per-repo by exporting SESSION_BASE_BRANCH before calling these scripts
# (e.g. in your shell profile, or a wrapper script) — set it to match
# whatever CONTRIBUTING.md calls the integration branch. This repo uses "dev".
SESSION_BASE_BRANCH="${SESSION_BASE_BRANCH:-dev}"

# Resolve the main repo dir (the non-worktree root). Works from any cwd
# inside the repo, including worktrees.
main_repo_dir() {
  local common
  common="$(git rev-parse --git-common-dir 2>/dev/null)" || return 1
  # --git-common-dir returns a path; its parent is the main working tree root.
  # If --git-common-dir returned a relative path, absolutize against cwd.
  # Absolute forms: POSIX (/foo) and Git-Bash Windows drive-letter (C:/foo,
  # C:\foo) — the latter is what git emits from a worktree on Windows, and
  # must NOT be treated as relative or it gets pwd prepended into a broken path.
  case "$common" in
    /*) ;;
    [A-Za-z]:[/\\]*) ;;
    *) common="$(pwd)/$common" ;;
  esac
  # Parent of the common-dir path (the git dir) is the main worktree root.
  (cd "$(dirname "$common")" && pwd)
}

# Derive an 8-char lowercase-hex session hash.
# Prefers $TERM_SESSION_ID (stable per terminal window); falls back to random.
derive_hash() {
  if [[ -n "${TERM_SESSION_ID:-}" ]]; then
    # Filter to [0-9a-f], lowercase, take first 8. If filter yields <8 chars,
    # fall through to random fallback.
    local h
    h="$(printf '%s' "$TERM_SESSION_ID" | tr 'A-Z' 'a-z' | tr -cd '0-9a-f' | cut -c1-8)"
    if [[ ${#h} -eq 8 ]]; then
      printf '%s' "$h"
      return
    fi
  fi
  openssl rand -hex 4
}

# Normalize a slug: lowercase, non-[a-z0-9-] -> '-', collapse '-' runs, trim.
normalize_slug() {
  local s="$1"
  printf '%s' "$s" \
    | tr 'A-Z' 'a-z' \
    | tr -c 'a-z0-9-' '-' \
    | tr -s '-' \
    | sed 's/^-//; s/-$//'
}

# Extract the session key (<hash>-<slug>[-N]) from a worktree path.
# Prints the key on success, empty string on no match. Never exits non-zero.
#
# Accepts either:
#   - the worktree dir itself: .worktrees/session-abc12345-slug
#   - any subdir of the worktree: .worktrees/session-abc12345-slug/nested/file
#   - the basename alone: session-abc12345-slug
#
# Used by end-session.sh, posttool-heartbeat.sh, and list-sessions.sh so the
# regex lives in exactly one place.
key_from_worktree_path() {
  local path="$1"
  # Try full-path match first (handles "anywhere under a worktree").
  if [[ "$path" =~ \.worktrees/session-([0-9a-f]+-[a-z0-9-]+)(/|$) ]]; then
    printf '%s' "${BASH_REMATCH[1]}"
    return 0
  fi
  # Fall back to basename match (handles "basename alone").
  local base
  base="$(basename "$path")"
  if [[ "$base" =~ ^session-([0-9a-f]+-[a-z0-9-]+)$ ]]; then
    printf '%s' "${BASH_REMATCH[1]}"
    return 0
  fi
  return 0   # no match, empty output
}

# Absolute path to a sentinel file for a given session key.
# Session key is <hash>-<slug>[-N] — the suffix of the worktree dir name
# after `session-`. Example: for worktree .worktrees/session-deadbeef-fnol-demo
# the session key is `deadbeef-fnol-demo`.
# Respects SENTINEL_DIR_OVERRIDE for testing. Returns non-zero if the main
# repo dir can't be resolved (outside a git repo) and no override is set.
sentinel_path() {
  local key="$1" dir
  if [[ -n "${SENTINEL_DIR_OVERRIDE:-}" ]]; then
    dir="$SENTINEL_DIR_OVERRIDE"
  else
    local root
    root="$(main_repo_dir)" || return 1
    dir="$root/.claude/sessions"
  fi
  printf '%s/%s.json' "$dir" "$key"
}

# Write a sentinel file. Args: key, branch, worktree-relative-path, intent.
# `key` is <hash>-<slug>[-N] (the worktree dir suffix after `session-`).
# The sentinel's session_id field stores the key verbatim.
# Creates the sessions dir if missing. Uses Node.js for safe JSON encoding
# (no jq dependency). ISO-8601 UTC timestamp.
# Fails loudly (non-zero return) if node fails or the sessions dir can't be created.
sentinel_write() {
  local key="$1" branch="$2" worktree="$3" intent="$4"
  local dir path now json
  dir="${SENTINEL_DIR_OVERRIDE:-$(main_repo_dir)/.claude/sessions}"
  [[ -n "$dir" && "$dir" != "/.claude/sessions" ]] || {
    echo "sentinel_write: could not resolve sessions dir (not in a git repo?)" >&2
    return 1
  }
  path="$dir/$key.json"
  mkdir -p "$dir" || return 1
  now="$(date -u +%Y-%m-%dT%H:%M:%SZ)" || return 1
  # Capture node output into a variable so an empty/failed node run doesn't
  # leave a corrupt .tmp file that gets promoted by mv.
  json="$(node -e '
    const [key, term, started, worktree, branch, intent] = process.argv.slice(1);
    process.stdout.write(JSON.stringify({
      session_id: key,
      term_session_id: term,
      started_at: started,
      last_heartbeat: started,
      worktree,
      branch,
      intent,
      state: "active",
    }, null, 2));
  ' "$key" "${TERM_SESSION_ID:-}" "$now" "$worktree" "$branch" "$intent")" || {
    echo "sentinel_write: node failed" >&2
    return 1
  }
  if ! printf '%s' "$json" > "$path.tmp"; then
    rm -f "$path.tmp"
    return 1
  fi
  if ! mv "$path.tmp" "$path"; then
    rm -f "$path.tmp"
    return 1
  fi
}

# Read a single top-level field from a sentinel JSON file by session key.
# Prints empty string if the file or field is missing. Never exits non-zero.
sentinel_read_field() {
  local key="$1" field="$2"
  local path
  path="$(sentinel_path "$key")" || return 0
  [[ -f "$path" ]] || return 0
  node -e '
    const fs = require("fs");
    try {
      const data = JSON.parse(fs.readFileSync(process.argv[1], "utf8"));
      const v = data[process.argv[2]];
      if (v !== undefined && v !== null) process.stdout.write(String(v));
    } catch { /* silent */ }
  ' "$path" "$field"
}

# Update a single field atomically. Rewrites the whole JSON.
# - Missing file is a silent no-op (heartbeat fire-and-forget contract).
# - Node failure or mv failure is LOUD (stderr + non-zero return) — distinguishes
#   "file didn't exist" (expected) from "file exists but write failed" (real bug).
sentinel_update_field() {
  local key="$1" field="$2" value="$3" path
  path="$(sentinel_path "$key")" || return 0
  [[ -f "$path" ]] || return 0
  if ! node -e '
    const fs = require("fs");
    const [path, field, value] = process.argv.slice(1);
    const data = JSON.parse(fs.readFileSync(path, "utf8"));
    data[field] = value;
    fs.writeFileSync(path + ".tmp", JSON.stringify(data, null, 2));
  ' "$path" "$field" "$value" 2>/dev/null; then
    rm -f "$path.tmp"
    echo "sentinel_update_field: failed to update $path" >&2
    return 1
  fi
  mv "$path.tmp" "$path"
}

# Print a reason and return 0 when end-session must NOT push <branch>:
#   - its PR is already merged (squash-merge leaves the local branch "ahead"), or
#   - it was pushed before (upstream configured) but the remote branch is gone
#     (deleted by --delete-branch). Pushing would resurrect it.
# Return 1 when a push is appropriate. Lookup failures (no gh, offline) fall
# through to "push" except ls-remote, which only counts when it cleanly says "absent".
push_skip_reason() {
  local branch="$1" merged rc
  # Merged only counts if the local tip is exactly what was merged; later commits must still push.
  merged="$(gh pr list --head "$branch" --state merged --json headRefOid --jq '.[].headRefOid' 2>/dev/null || true)"
  if [[ -n "$merged" ]] && grep -qx "$(git rev-parse "$branch")" <<<"$merged"; then
    echo "PR for $branch is already merged"
    return 0
  fi
  if [[ -n "$(git config --get "branch.$branch.remote" 2>/dev/null)" ]]; then
    rc=0
    git ls-remote --exit-code --heads origin "$branch" >/dev/null 2>&1 || rc=$?
    if [[ "$rc" -eq 2 ]]; then
      echo "remote branch $branch no longer exists (deleted after a prior push)"
      return 0
    fi
  fi
  return 1
}
