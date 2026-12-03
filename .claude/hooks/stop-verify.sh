#!/usr/bin/env bash
# claude/hooks/stop-verify.sh.template
#
# Templated Stop hook: runs whenever Claude tries to end its turn, and
# blocks the stop until the consuming repo's own "done" check passes.
# Modeled on the Stop hook example in Anthropic's Claude Code docs
# (https://code.claude.com/docs/en/best-practices#enforce-the-check-with-a-stop-hook):
#
#   "Exit code 2 is what blocks the stop. Whatever the command prints to
#    stderr goes back to Claude as the reason it can't finish yet."
#
# CUSTOMIZE: replace the placeholder command below with this repo's real
# check (test suite, typecheck, lint — whatever "done" means here). It
# must be silent on success; only failure output is worth sending back
# to Claude, which is why it's redirected to stderr.
#
# If this repo has no check worth gating every stop on, delete this file
# and the template entry in claude/settings.json instead of filling in
# a placeholder (see root CLAUDE.md's "no CONSTRAINTS.md by design" note
# for the kind of repo that's true for).
#
# Once deployed, this lives at the consumer's .claude/hooks/stop-verify.sh
# (dotted, .template dropped) — see claude/SESSION_MANAGEMENT.md's
# "Adopting this" section for why scaffolding's own copy is undotted.
set +e

# Skip until the Gradle project exists (issue: bootstrap).
[ -f gradlew ] || exit 0
./gradlew -q :core:test 1>&2 || exit 2
exit 0
