#!/usr/bin/env bash
set -euo pipefail

# Prunes ephemeral GitHub Actions workflow artifacts to prevent hitting the
# GitHub Free 500 MB Actions artifact storage quota.
# Never modifies or deletes GitHub Releases or tags.
#
# Usage:
#   prune_github_artifacts.sh prune-old      # Deletes artifacts from prior runs (workflow_run.id != GITHUB_RUN_ID)
#   prune_github_artifacts.sh prune-current  # Deletes temporary transfer artifacts from the current run after release publish

MODE="${1:-prune-old}"
REPO="${GITHUB_REPOSITORY:-}"
CURRENT_RUN_ID="${GITHUB_RUN_ID:-}"

if [ -z "$REPO" ]; then
  echo "WARNING: GITHUB_REPOSITORY is not set; skipping artifact cleanup."
  exit 0
fi

if ! command -v gh >/dev/null 2>&1; then
  echo "WARNING: gh CLI is unavailable; skipping artifact cleanup."
  exit 0
fi

LIST_JSON="$(mktemp)"
trap 'rm -f "$LIST_JSON"' EXIT

if ! gh api --paginate "repos/${REPO}/actions/artifacts?per_page=100" --jq '.artifacts[] | {id: .id, name: .name, expired: .expired, size_in_bytes: .size_in_bytes, run_id: (.workflow_run.id // 0)}' >"$LIST_JSON" 2>/dev/null; then
  echo "WARNING: Could not list Actions artifacts (check actions: write permission); continuing."
  exit 0
fi

IDS_TO_DELETE="$(python3 - "$LIST_JSON" "$MODE" "$CURRENT_RUN_ID" <<'PY'
import json, sys

path, mode, current_run = sys.argv[1], sys.argv[2], sys.argv[3].strip()
current_id = int(current_run) if current_run.isdigit() else -1

artifacts = []
with open(path, "r", encoding="utf-8") as fh:
    for line in fh:
        line = line.strip()
        if not line:
            continue
        try:
            artifacts.append(json.loads(line))
        except json.JSONDecodeError:
            continue

selected = []
for art in artifacts:
    if art.get("expired"):
        continue
    run_id = int(art.get("run_id") or 0)
    art_id = art.get("id")
    if art_id is None:
        continue
    if mode == "prune-current":
        if current_id > 0 and run_id == current_id:
            selected.append((art_id, art.get("name", ""), int(art.get("size_in_bytes") or 0)))
    else:
        if current_id <= 0 or run_id != current_id:
            selected.append((art_id, art.get("name", ""), int(art.get("size_in_bytes") or 0)))

for art_id, name, size in selected:
    print(f"{art_id}|{size}|{name}")
PY
)"

if [ -z "$IDS_TO_DELETE" ]; then
  echo "Artifact cleanup (${MODE}): no matching artifacts to prune."
  exit 0
fi

DELETED_COUNT=0
FREED_BYTES=0
while IFS='|' read -r art_id art_size art_name; do
  [ -z "$art_id" ] && continue
  if gh api -X DELETE "repos/${REPO}/actions/artifacts/${art_id}" >/dev/null 2>&1; then
    DELETED_COUNT=$((DELETED_COUNT + 1))
    FREED_BYTES=$((FREED_BYTES + art_size))
    echo "Deleted Actions artifact #${art_id} (${art_name}, ${art_size} bytes)"
  else
    echo "WARNING: Could not delete Actions artifact #${art_id} (${art_name}); continuing."
  fi
done <<< "$IDS_TO_DELETE"

FREED_MB="$(python3 -c "print(f'{${FREED_BYTES} / (1024 * 1024):.2f}')")"
echo "Artifact cleanup (${MODE}) complete: removed ${DELETED_COUNT} artifact(s), freed ~${FREED_MB} MB."
