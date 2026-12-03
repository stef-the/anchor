# Working in this repo

Anchor: a free, public Android focus/app-blocking app with a Partner Lock. Governance comes from the org scaffolding conventions (issue board, worktree sessions, constraints-as-contract), adapted for a public Android repo.

## Before you do anything here

- Read `CONTRIBUTING.md` and `CONSTRAINTS.md`. Don't weaken the bar to make a change pass.
- Read `docs/architecture.md` and `docs/partner-lock.md` before touching `core`, `partner-lock` or `blocking`.
- **Test-first for `core` and `partner-lock`.** A wrong answer there is a lock that opens when it shouldn't, or never opens.
- This repo is **public**. No emails, tokens, private repo links or personal data in commits, issues, PRs or docs.

## Handoff boundary

An agent prepares everything up to a release; **a human signs and publishes**. Agents never handle signing keys, never publish a release, and never change the PIN-storage scheme (`partner-lock` hashing parameters) without a decision issue. Treat as human decisions: any permission added to the manifest, any network call, anything weakening a `CONSTRAINTS.md` row.

A handoff carries a structured package (task, work completed, reason for handoff), not a free-text summary. Agent-to-agent escalation is a routing decision; agent-to-human escalation is a judgment call (stakes, low confidence, exhausted retries). Name which one you are making.

## People

Stef (`@stef-the`) owns the repo. Merge gate is green CI plus an agentic review pass.

## Working the issue board

Project: https://github.com/users/stef-the/projects/3. Labels: `agent:*`, `status:*` (backlog/ready/in-progress/in-review, `status:blocked` is a flag), `priority:*`, `type:*`, `module:*` (core, blocking, partner-lock, app, docs, ci).

- **One issue at a time.** File new issues for anything else you notice; don't ask, just file.
- **Claim before you start:** `.claude/scripts/new-session.sh <slug> "<intent>" <issue#>` creates a worktree and claims the issue. Never `git checkout` in the main dir. See `docs/agents/SESSION_MANAGEMENT.md` and `docs/agents/AUTONOMOUS_OPERATION_PROTOCOL.md`.
- **Blocked? Flag it and switch** to another `status:ready` issue. Comment on the issue whenever status changes.
- **No current issue?** Take the highest-priority `status:ready`, with fresh context.
- `type:decision` issues are closed by writing the decision into the issue, not by code.
- **No session reports in repo root.** Use `docs/sessions/` or don't commit.

## Verifying dispatched work

Check `git status`/`git log` yourself after any subagent returns, and re-run the full test suite after a batch of fixes. Sequence fixes that touch overlapping files.

## Vault

Project context for other devices lives in the author's Obsidian vault under `Projects/Anchor/`. The repo is the source of truth for facts; the vault links to it. Update the vault Status note when a milestone closes.

## Architecture status

Gradle project exists (Kotlin, Compose, AGP 9, version catalog, wrapper) with modules `core`, `partner-lock`, `blocking`, `app`. No logic yet; ktlint, detekt and tiered JaCoCo gates are wired and enforced.
