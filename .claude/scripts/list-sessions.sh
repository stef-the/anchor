#!/usr/bin/env bash
# claude/scripts/list-sessions.sh — print a summary of all session sentinels.
#
# Usage:
#   claude/scripts/list-sessions.sh              # print summary
#   claude/scripts/list-sessions.sh --prune-stale [--force]
#
# Exit codes:
#   0 - success (including empty-state and no-sessions-dir)
#   2 - unknown argument
#
# See claude/SESSION_MANAGEMENT.md.
set -u
set -o pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/session-lib.sh"

PRUNE=""
PRUNE_FORCE=""
for arg in "$@"; do
  case "$arg" in
    --prune-stale) PRUNE=1 ;;
    --force)       PRUNE_FORCE=1 ;;
    *) echo "unknown arg: $arg" >&2; exit 2 ;;
  esac
done

if ! repo_root="$(main_repo_dir 2>/dev/null)"; then
  echo "list-sessions.sh: not in a git repo." >&2
  exit 3
fi
sessions_dir="$repo_root/.claude/sessions"

if [[ ! -d "$sessions_dir" ]]; then
  echo "No active sessions."
  exit 0
fi

shopt -s nullglob
files=("$sessions_dir"/*.json)
shopt -u nullglob
if [[ ${#files[@]} -eq 0 ]]; then
  echo "No active sessions."
  exit 0
fi

# Categorize each sentinel via Node.js (clean JSON parsing + time math).
summary="$(node -e '
  const fs = require("fs");
  const path = require("path");
  const dir = process.argv[1];
  const nowMs = Date.now();
  const TWO_HOURS_MS = 2 * 3600 * 1000;
  const active = [], stale = [], ended = [];
  for (const f of fs.readdirSync(dir).filter(f => f.endsWith(".json"))) {
    let d;
    try { d = JSON.parse(fs.readFileSync(path.join(dir, f), "utf8")); }
    catch { continue; }
    const hb = Date.parse(d.last_heartbeat || d.started_at || 0);
    const ageMs = nowMs - hb;
    const rec = {
      id: d.session_id || "",
      branch: d.branch || "",
      worktree: d.worktree || "",
      intent: (d.intent || "").slice(0, 80),
      ageMin: Math.max(0, Math.round(ageMs / 60000)),
      state: d.state || "active",
      stale: ageMs > TWO_HOURS_MS,
    };
    if (rec.state === "ended") ended.push(rec);
    else if (rec.stale) stale.push(rec);
    else active.push(rec);
  }
  const pad = (s, n) => (s + " ".repeat(n)).slice(0, n);
  function humanAge(min) {
    if (min < 60) return `${min}m ago`;
    const h = Math.floor(min / 60);
    return `${h}h ago`;
  }
  const lines = [];
  lines.push(`Active sessions (${active.length}):`);
  if (active.length === 0) lines.push("  (none)");
  for (const r of active.slice(0, 10)) {
    lines.push(`  ${pad(r.id, 32)}  ${pad(r.branch, 36)}  active  (started ${humanAge(r.ageMin)})`);
    lines.push(`    intent: ${r.intent}`);
    lines.push(`    worktree: ${r.worktree}`);
  }
  lines.push("");
  lines.push(`Stale (last heartbeat >2h, likely dead): ${stale.length}`);
  for (const r of stale.slice(0, 10)) {
    lines.push(`  ${pad(r.id, 32)}  ${pad(r.branch, 36)}  stale   (last heartbeat ${humanAge(r.ageMin)})`);
  }
  lines.push(`Ended: ${ended.length}`);
  console.log(lines.join("\n"));
' "$sessions_dir")"

if [[ -z "$summary" ]]; then
  echo "No active sessions."
  exit 0
fi
echo "$summary"

if [[ -n "$PRUNE" ]]; then
  echo
  echo "Pruning stale sessions..."
  if ! main_repo_dir > /dev/null 2>&1; then
    echo "ERROR: --prune-stale must run inside a git repo." >&2
    exit 3
  fi
  cd "$repo_root"
  if ! git fetch origin "$SESSION_BASE_BRANCH" --quiet 2>/dev/null; then
    echo "WARNING: git fetch origin $SESSION_BASE_BRANCH failed; merge check will use local origin/$SESSION_BASE_BRANCH." >&2
  fi
  origin_base_available=""
  if git rev-parse --verify --quiet "origin/$SESSION_BASE_BRANCH" > /dev/null; then
    origin_base_available=1
  elif [[ -z "$PRUNE_FORCE" ]]; then
    echo "ERROR: origin/$SESSION_BASE_BRANCH ref missing; cannot verify merge status." >&2
    echo "       Run 'git fetch origin $SESSION_BASE_BRANCH' or pass --force to prune without merge check." >&2
    exit 3
  else
    echo "WARNING: origin/$SESSION_BASE_BRANCH ref missing; pruning without merge-safety check (--force)." >&2
  fi

  shopt -s nullglob
  for f in "$sessions_dir"/*.json; do
    hb="$(node -e 'try { console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).last_heartbeat||"") } catch { }' "$f" 2>/dev/null)"
    if [[ -z "$hb" ]]; then
      echo "  WARNING: couldn't parse $(basename "$f"), skipping (manual cleanup needed)." >&2
      continue
    fi
    age_ok="$(node -e 'const t=Date.parse(process.argv[1]);console.log((Date.now()-t)>7200000?"y":"n")' "$hb")"
    [[ "$age_ok" != "y" ]] && continue
    key="$(basename "$f" .json)"
    branch="$(node -e 'try { console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).branch||"") } catch { }' "$f" 2>/dev/null)"
    wt="$(node -e 'try { console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).worktree||"") } catch { }' "$f" 2>/dev/null)"

    safe_to_prune=""
    merge_status="unchecked"
    if [[ -n "$origin_base_available" && -n "$branch" ]] && git rev-parse --verify "$branch" > /dev/null 2>&1; then
      ahead="$(git rev-list --count "origin/$SESSION_BASE_BRANCH..$branch" 2>/dev/null || echo 999)"
      if [[ "$ahead" == "0" ]]; then
        safe_to_prune=1
        merge_status="merged-or-zero-ahead"
      elif git merge-base --is-ancestor "$branch" "origin/$SESSION_BASE_BRANCH" 2>/dev/null; then
        safe_to_prune=1
        merge_status="merged"
      else
        merge_status="ahead-of-base"
      fi
    elif [[ -z "$origin_base_available" ]]; then
      merge_status="origin-base-unavailable"
    else
      safe_to_prune=1   # branch ref already gone, nothing to preserve
      merge_status="branch-gone"
    fi

    if [[ -z "$safe_to_prune" && -z "$PRUNE_FORCE" ]]; then
      case "$merge_status" in
        ahead-of-base) echo "  SKIP $key (branch $branch has unmerged commits ahead; pass --force to prune anyway)" ;;
        origin-base-unavailable) echo "  SKIP $key (couldn't verify merge status against origin/$SESSION_BASE_BRANCH; pass --force to prune anyway)" ;;
        *) echo "  SKIP $key ($merge_status)" ;;
      esac
      continue
    fi

    # Worktree-path validation before filesystem mutation. Accept only
    # paths that start with ".worktrees/" and contain no ".." segment and
    # are not absolute.
    if [[ -n "$wt" ]]; then
      if [[ "$wt" == /* || "$wt" == *..* || "$wt" != .worktrees/* ]]; then
        echo "  REFUSED $key (sentinel worktree path '$wt' is unsafe — not deleting anything)" >&2
        continue
      fi
      wt_abs="$repo_root/$wt"
      if [[ -d "$wt_abs" ]]; then
        if ! git worktree remove --force "$wt_abs" 2>/dev/null; then
          rm -rf "$wt_abs"
        fi
      fi
    fi
    rm -f "$f"
    echo "  PRUNED $key (branch $branch preserved, $merge_status)"
  done
  shopt -u nullglob
fi
