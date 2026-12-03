# Autonomous operation protocol

How agent sessions coordinate on this repo's issue board, and when they stop for a human.

## The board is the source of truth

Not a session's memory or a chat transcript. GitHub issue and Projects state is the only thing every session, on any machine, reads consistently. Two sessions trusting their own picture of "what's free" is how duplicate work happens.

## Claiming work

1. Pick the highest-priority `status:ready` issue. Don't invent work or idle.
2. Claim before starting: `.claude/scripts/claim-issue.sh <n>` (or `new-session.sh ... <n>`). If a claim fails, someone has it; pick another.
3. If you must claim by hand: check assignees and `status:in-progress`, then comment immediately.

## Claim conflicts

The earlier claim wins, judged by the issue's event timeline, not by who is further along. The later claimant backs off at once: comment, revert anything pushed to a shared branch, pick another issue. Don't merge two sessions' duplicate efforts; discard one.

## Unplanned situations

Stop, state the situation plainly, and let the human decide, instead of silently picking a plausible response. Known cases:

- **An API call reports failure but may have succeeded** (merge returning 502, `gh pr checks` showing nothing yet): verify real state (`gh pr view --json state,mergedAt`, `gh run list` for the head SHA) before retrying or reporting failure.
- **A permission or sandbox block** (force-push, admin-override merge): working as intended. Never retry with `--force`/`--admin`. Explain what you wanted and why; the human may grant it.
- **Worktree points at the wrong repo:** check `git remote -v` before writing. If a workaround is needed, state it plainly in the final report.
- **A cited source doesn't say what you claimed:** substitute a verified source or drop the point, and say so in the PR. Never force a citation to fit.
- **Anything else:** state what happened, what you considered, a recommendation; then wait.

## Human-in-the-loop boundary

Always a human: destructive or irreversible actions; weakening a `CONSTRAINTS.md` row or disabling a required check; decisions with no derivable answer from the docs; signing or publishing a release; changing the PIN-storage scheme; adding a manifest permission or a network call. Everything else, proceed: file issues, take `status:ready` work, build what is already specified.

## Audit trail

Comment on the issue when its status changes or you hit an exception. State workarounds in the PR description. A merged PR's body (`Closes #N` plus what was actually built) is the record, written for someone who wasn't watching.
