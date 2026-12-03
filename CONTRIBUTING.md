# Contributing

## Branches

- `main` — stable. Never pushed to directly.
- `dev` — integration branch and default branch. Nothing auto-deploys from it.
- `feature/<desc>`, `fix/<desc>`, `docs/<desc>`, `chore/<desc>` — branch off `dev`, PR back into `dev`. Kebab-case, short-lived. Enforced by the `validate-naming` CI job. Agent sessions use `session/<key>` worktree branches (see `docs/agents/SESSION_MANAGEMENT.md`) and rename to this form for the PR.

## Pull requests

- Title: `<type>(<module>): <description>`, imperative, lowercase. Modules: `core`, `blocking`, `partner-lock`, `app`, `docs`, `ci`.
- The PR body must reference an issue (`Closes #N` / `Part of #N`). CI fails otherwise, so spec the work as an issue first.
- Merge gate: green CI plus an agentic review pass (`/code-review` or the `reviewer` agent) with findings addressed. Human approval is optional.
- Keep PRs small (100-300 lines; split anything near 1000). Delete the branch after merge.

## Commits

One logical change each, imperative, explaining why: `feat(core): add lockout backoff to PIN verifier`.

## Before you write anything

Read `CLAUDE.md` and `CONSTRAINTS.md`.
