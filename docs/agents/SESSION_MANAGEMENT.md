# Parallel session management

Several Claude Code sessions sharing one working tree corrupt each other: any `git checkout` in one session clobbers another's in-flight edits and untracked files. Worktree-per-session (plain git) removes the collision; these scripts and hooks make it the default path.

```
.claude/scripts/new-session.sh <slug> "<intent>" [issue#]   # worktree + branch session/<key> off dev + sentinel, claims the issue
  work, commit and test INSIDE .worktrees/session-<key>/    # PostToolUse hook keeps a heartbeat on the sentinel
  PR + merge via CONTRIBUTING.md                            # rename the branch to feature/<desc> etc. for the PR
.claude/scripts/end-session.sh                              # pushes (unless PR merged / remote branch deleted), removes the worktree and sentinel
.claude/scripts/list-sessions.sh                            # lists active sessions; --prune removes merged ones
```

- **Never `git checkout <branch>` in the main repo dir.** The `PreToolUse` hook warns (non-blocking) if you do.
- `SessionStart` prints active sibling sessions so you see what is in flight before picking a task.
- `claim-issue.sh <n>` assigns the issue and sets the board Status to In Progress; it fails loudly if another session already holds it. It reads then writes, so it is not a true compare-and-swap; two sessions in the same second can both pass. If that is ever hit, switch to an atomic label add as the mutex.
- Commit `.claude/settings.json`; keep `.claude/settings.local.json` untracked.
- Base branch is `dev` (`SESSION_BASE_BRANCH` in `session-lib.sh`).
- Limitation: single-machine. Cross-machine coordination goes through the issue board (see `AUTONOMOUS_OPERATION_PROTOCOL.md`).
- Requirements: bash, git, `gh`, `python3`, `node` on PATH (on Windows, check `python3` is real Python, not the Store stub).
