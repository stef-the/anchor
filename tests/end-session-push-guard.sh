#!/usr/bin/env bash
# Self-check for push_skip_reason (session-lib.sh). Throwaway repos in the OS temp dir.
# Usage: tests/end-session-push-guard.sh   (exit 0 = pass)
set -eu
LIB="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.claude/scripts" && pwd)/session-lib.sh"
source "$LIB"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@example.invalid GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@example.invalid
git init -q --bare "$T/remote.git"
git clone -q "$T/remote.git" "$T/w" 2>/dev/null
cd "$T/w"
git commit -q --allow-empty -m base; git push -q origin HEAD:dev
mkdir "$T/bin"; export PATH="$T/bin:$PATH"
stub_gh() { printf '#!/bin/sh\necho %s\n' "$1" > "$T/bin/gh"; chmod +x "$T/bin/gh"; }
fail=0
expect() { # name want(skip|push)
  local got=push; push_skip_reason "$3" >/dev/null && got=skip
  [[ "$got" == "$2" ]] || { echo "FAIL: $1 (want $2, got $got)"; fail=1; }
}
git switch -q -c never; git commit -q --allow-empty -m x
stub_gh ""; expect "never-pushed branch pushes" push never
git push -q -u origin never
expect "pushed and still on remote pushes" push never
stub_gh "$(git rev-parse never)"; expect "merged PR at same tip skips" skip never
git commit -q --allow-empty -m later; expect "commits after merge still push" push never
git reset -q --hard HEAD~1
stub_gh ""; git push -q origin --delete never
expect "remote deleted after prior push skips" skip never
[[ $fail -eq 0 ]] && echo "push guard OK"; exit $fail
