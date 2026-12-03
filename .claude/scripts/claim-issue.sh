#!/usr/bin/env bash
# claude/scripts/claim-issue.sh — atomically claim a board issue: assign it
# to the current agent and flip its Projects v2 Status to "In Progress".
# Fails loudly if another agent already claimed it (Status already past
# Ready/Backlog), so two concurrent sessions don't duplicate the same work
# -- see knowledge-base/issue-claiming-for-concurrent-agents.md.
#
# Usage: claude/scripts/claim-issue.sh <issue-number> [owner/repo]
#
# Override the board via CLAIM_PROJECT_OWNER/CLAIM_PROJECT_NUMBER env vars
# (defaults: stef-the, project 3).
#
# NOTE: user-owned board (stef-the), so the query uses user(), not organization().
# ponytail: read-then-write on the Status field is not a true
# compare-and-swap -- two agents racing within the same window could both
# pass the check before either writes. Upgrade path if that's ever
# actually hit: an atomic label add (gh issue edit --add-label is
# server-side atomic) as the real mutex instead of the Status field.
set -eu
set -o pipefail

owner="${CLAIM_PROJECT_OWNER:-stef-the}"
number="${CLAIM_PROJECT_NUMBER:-3}"

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <issue-number> [owner/repo]" >&2
  exit 2
fi
issue_number="$1"
repo="${2:-stef-the/anchor}"

# Resolve the Status field's id and its "In Progress" option id at
# runtime (per project-board/setup.py's 5-stage STATUS_OPTIONS set) rather
# than hardcoding them, so this script stays correct if copied into
# another repo's .claude/ with a differently-numbered project.
# -F for $number: it's Int! (see
# knowledge-base/github-projects-v2-graphql-typed-variables.md -- -f would
# send it as the string "2" and GraphQL would reject it).
fields_json="$(gh api graphql -f query='
  query($login: String!, $number: Int!) {
    user(login: $login) { projectV2(number: $number) { id
      fields(first: 20) { nodes { ... on ProjectV2SingleSelectField { id name options { id name } } } }
    } } }' -f login="$owner" -F number="$number")"

read -r project_id field_id in_progress_id <<<"$(printf '%s' "$fields_json" | python3 -c '
import json, sys
d = json.load(sys.stdin)["data"]["user"]["projectV2"]
status = next(f for f in d["fields"]["nodes"] if f and f.get("name") == "Status")
opt = next(o for o in status["options"] if o["name"] == "In Progress")
print(d["id"], status["id"], opt["id"])
')"

item_id="$(gh project item-add "$number" --owner "$owner" \
  --url "https://github.com/$repo/issues/$issue_number" --format json -q .id)"

current_status="$(gh api graphql -f query='
  query($id: ID!) {
    node(id: $id) { ... on ProjectV2Item {
      fieldValueByName(name: "Status") { ... on ProjectV2ItemFieldSingleSelectValue { name } }
    } } }' -f id="$item_id" -q '.data.node.fieldValueByName.name // ""')"

case "$current_status" in
  "In Progress"|"In Review"|"Done")
    echo "ERROR: issue #$issue_number is already claimed (Status: $current_status)." >&2
    exit 1
    ;;
esac

gh issue edit "$issue_number" -R "$repo" --add-assignee @me

# Every variable in this mutation is ID!/String! (no Int!/Boolean!/enum),
# so plain -f is correct here -- -F is only needed for non-string types.
gh api graphql -f query='
  mutation($projectId: ID!, $itemId: ID!, $fieldId: ID!, $optionId: String!) {
    updateProjectV2ItemFieldValue(input: {
      projectId: $projectId, itemId: $itemId, fieldId: $fieldId,
      value: { singleSelectOptionId: $optionId }
    }) { projectV2Item { id } }
  }' \
  -f projectId="$project_id" \
  -f itemId="$item_id" \
  -f fieldId="$field_id" \
  -f optionId="$in_progress_id" >/dev/null

echo "Claimed issue #$issue_number: assigned to $(gh api user -q .login), Status -> In Progress"
