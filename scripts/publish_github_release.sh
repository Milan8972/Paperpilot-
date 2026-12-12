#!/usr/bin/env bash
set -euo pipefail

# Idempotent, verifiable GitHub Release publisher for PaperPilot.
# Subcommands:
#   verify   - Validate tags, binary/archive integrity, stage release-bundle/, generate SHA256SUMS.txt
#   publish  - Create or update GitHub Release without deleting existing releases or tags,
#              safely replace assets with --clobber, verify remote sizes, and remove superseded
#              same-version signing-variant assets only after verification succeeds.

MODE="${1:-}"
if [ -z "$MODE" ]; then
  echo "Usage: $0 <verify|publish>" >&2
  exit 1
fi

SEMVER_TAG_REGEX='^v[0-9]+\.[0-9]+\.[0-9]+([.-][0-9A-Za-z.-]+)?$'
ANDROID_ASSETS_DIR="${ANDROID_ASSETS_DIR:-release-assets/android}"
WINDOWS_ASSETS_DIR="${WINDOWS_ASSETS_DIR:-release-assets/windows}"
BUNDLE_DIR="${BUNDLE_DIR:-release-bundle}"
NOTES_FILE="${NOTES_FILE:-release-notes.md}"
MIN_ASSET_BYTES="${MIN_ASSET_BYTES:-1048576}"
UPLOAD_MAX_ATTEMPTS="${UPLOAD_MAX_ATTEMPTS:-3}"
UPLOAD_RETRY_DELAY_SECONDS="${UPLOAD_RETRY_DELAY_SECONDS:-5}"

require_env() {
  local name="$1"
  local val="${!name:-}"
  if [ -z "$val" ]; then
    echo "ERROR: Required environment variable '$name' is missing or empty." >&2
    exit 1
  fi
}

validate_safe_filename() {
  local label="$1"
  local name="$2"
  if [ -z "$name" ]; then
    echo "ERROR: $label filename is empty." >&2
    exit 1
  fi
  if [[ "$name" == */* || "$name" == *..* || "$name" == *[[:space:]]* ]]; then
    echo "ERROR: $label filename '$name' contains disallowed characters." >&2
    exit 1
  fi
}

file_size_bytes() {
  local path="$1"
  python3 - "$path" <<'PY'
import os, sys
print(os.path.getsize(sys.argv[1]))
PY
}

cmd_verify() {
  require_env RELEASE_TAG
  require_env WIN_TAG
  require_env APK_NAME
  require_env AAB_NAME
  require_env SETUP_EXE
  require_env MSIX_NAME
  require_env PORTABLE_ZIP

  if [ "$RELEASE_TAG" != "$WIN_TAG" ]; then
    echo "ERROR: Android tag ('$RELEASE_TAG') and Windows tag ('$WIN_TAG') do not match." >&2
    exit 1
  fi

  if [[ ! "$RELEASE_TAG" =~ $SEMVER_TAG_REGEX ]]; then
    echo "ERROR: Release tag '$RELEASE_TAG' must follow semantic version format (e.g. v1.0.1 or v0.1.0-main.abc1234)." >&2
    exit 1
  fi

  validate_safe_filename "APK" "$APK_NAME"
  validate_safe_filename "AAB" "$AAB_NAME"
  validate_safe_filename "Setup EXE" "$SETUP_EXE"
  validate_safe_filename "MSIX" "$MSIX_NAME"
  validate_safe_filename "Portable ZIP" "$PORTABLE_ZIP"

  local apk_file="${ANDROID_ASSETS_DIR}/${APK_NAME}"
  local aab_file="${ANDROID_ASSETS_DIR}/${AAB_NAME}"
  local exe_file="${WINDOWS_ASSETS_DIR}/${SETUP_EXE}"
  local msix_file="${WINDOWS_ASSETS_DIR}/${MSIX_NAME}"
  local zip_file="${WINDOWS_ASSETS_DIR}/${PORTABLE_ZIP}"

  local f bytes
  for f in "$apk_file" "$aab_file" "$exe_file" "$msix_file" "$zip_file"; do
    if [ ! -f "$f" ] || [ ! -s "$f" ]; then
      echo "ERROR: Required release asset is missing or empty: $f" >&2
      exit 1
    fi
    bytes="$(file_size_bytes "$f")"
    if [ "$bytes" -lt "$MIN_ASSET_BYTES" ]; then
      echo "ERROR: Asset '$f' is unexpectedly small ($bytes bytes; minimum required: $MIN_ASSET_BYTES bytes)." >&2
      exit 1
    fi
  done

  # Validate Android APK archive integrity and core APK contents
  unzip -tq "$apk_file" >/dev/null
  local apk_entries
  apk_entries="$(unzip -Z1 "$apk_file")"
  grep -qx "AndroidManifest.xml" <<< "$apk_entries" || {
    echo "ERROR: APK '$apk_file' is missing AndroidManifest.xml." >&2
    exit 1
  }
  grep -qE '^classes[0-9]*\.dex$' <<< "$apk_entries" || {
    echo "ERROR: APK '$apk_file' is missing DEX bytecode (classes*.dex)." >&2
    exit 1
  }

  # Validate Android AAB archive integrity and BundleConfig.pb
  unzip -tq "$aab_file" >/dev/null
  local aab_entries
  aab_entries="$(unzip -Z1 "$aab_file")"
  grep -qx "BundleConfig.pb" <<< "$aab_entries" || {
    echo "ERROR: AAB '$aab_file' is missing BundleConfig.pb." >&2
    exit 1
  }

  # Validate Windows MSIX archive integrity and AppxManifest.xml
  unzip -tq "$msix_file" >/dev/null
  local msix_entries
  msix_entries="$(unzip -Z1 "$msix_file")"
  grep -qE '(^|/)AppxManifest\.xml$' <<< "$msix_entries" || {
    echo "ERROR: MSIX '$msix_file' is missing AppxManifest.xml." >&2
    exit 1
  }

  # Validate Windows Portable ZIP archive integrity and PaperPilot.exe
  unzip -tq "$zip_file" >/dev/null
  local zip_entries
  zip_entries="$(unzip -Z1 "$zip_file")"
  grep -qE '(^|/)PaperPilot\.exe$' <<< "$zip_entries" || {
    echo "ERROR: Portable ZIP '$zip_file' is missing PaperPilot.exe." >&2
    exit 1
  }

  # Validate Windows Setup EXE PE/MZ header
  local magic
  magic="$(head -c 2 "$exe_file" | tr -d '\0')"
  if [ "$magic" != "MZ" ]; then
    echo "ERROR: Windows Setup EXE '$exe_file' does not have a valid PE/MZ executable header." >&2
    exit 1
  fi

  # Stage clean release bundle
  rm -rf "$BUNDLE_DIR"
  mkdir -p "$BUNDLE_DIR"
  cp "$apk_file" "$aab_file" "$exe_file" "$msix_file" "$zip_file" "${BUNDLE_DIR}/"

  # Ensure no test/diagnostic reports leaked into the staged bundle
  if find "$BUNDLE_DIR" -type f \( -name '*.xml' -o -name '*.html' \) | grep -q .; then
    echo "ERROR: Test or diagnostic report files (.xml/.html) detected in '${BUNDLE_DIR}'." >&2
    exit 1
  fi

  # Generate and self-verify SHA-256 checksums in deterministic order
  (
    cd "$BUNDLE_DIR"
    LC_ALL=C sha256sum "$APK_NAME" "$AAB_NAME" "$SETUP_EXE" "$MSIX_NAME" "$PORTABLE_ZIP" > SHA256SUMS.txt
    sha256sum -c SHA256SUMS.txt >/dev/null
  )

  echo "Verified and staged all 5 binary assets + SHA256SUMS.txt for release '${RELEASE_TAG}':"
  ls -lh "$BUNDLE_DIR"
  cat "${BUNDLE_DIR}/SHA256SUMS.txt"
}

detect_existing_release() {
  # Sets global variables:
  #   RELEASE_EXISTS="true"|"false"
  #   EXISTING_RELEASE_ID=""
  #   EXISTING_IS_DRAFT="false"
  # Never deletes releases or tags. Distinguishes HTTP 404 from auth/API errors.
  RELEASE_EXISTS="false"
  EXISTING_RELEASE_ID=""
  EXISTING_IS_DRAFT="false"

  local resp_file err_file status
  resp_file="$(mktemp)"
  err_file="$(mktemp)"

  set +e
  gh api "repos/${GITHUB_REPOSITORY}/releases/tags/${RELEASE_TAG}" >"$resp_file" 2>"$err_file"
  status=$?
  set -e

  if [ "$status" -eq 0 ]; then
    local parsed
    parsed="$(python3 - "$resp_file" <<'PY'
import json, sys
with open(sys.argv[1], "r", encoding="utf-8") as fh:
    data = json.load(fh)
rel_id = data.get("id")
if rel_id is None:
    raise SystemExit("Malformed release JSON: missing id")
draft = "true" if data.get("draft") else "false"
print(f"{rel_id}|{draft}")
PY
)"
    RELEASE_EXISTS="true"
    EXISTING_RELEASE_ID="${parsed%%|*}"
    EXISTING_IS_DRAFT="${parsed##*|}"
    rm -f "$resp_file" "$err_file"
    return 0
  fi

  local combined_err
  combined_err="$(cat "$err_file" "$resp_file" 2>/dev/null || true)"
  rm -f "$resp_file" "$err_file"

  if ! grep -qiE 'HTTP 404|"status":[[:space:]]*"?404"?|Not Found' <<< "$combined_err"; then
    echo "ERROR: Failed to query GitHub Release '${RELEASE_TAG}' in '${GITHUB_REPOSITORY}'." >&2
    echo "Check workflow permissions (contents: write) and GH_TOKEN validity." >&2
    echo "GitHub CLI response: ${combined_err}" >&2
    exit 1
  fi

  # Also check draft releases (which /releases/tags/{tag} does not return) so reruns
  # never collide with an unpublished draft carrying the same tag_name.
  local list_file list_err list_status
  list_file="$(mktemp)"
  list_err="$(mktemp)"
  set +e
  gh api "repos/${GITHUB_REPOSITORY}/releases?per_page=100" >"$list_file" 2>"$list_err"
  list_status=$?
  set -e

  if [ "$list_status" -ne 0 ]; then
    local list_msg
    list_msg="$(cat "$list_err" "$list_file" 2>/dev/null || true)"
    rm -f "$list_file" "$list_err"
    echo "ERROR: Failed to inspect existing releases in '${GITHUB_REPOSITORY}': ${list_msg}" >&2
    exit 1
  fi

  local draft_match
  draft_match="$(python3 - "$list_file" "$RELEASE_TAG" <<'PY'
import json, sys
with open(sys.argv[1], "r", encoding="utf-8") as fh:
    releases = json.load(fh)
tag = sys.argv[2]
for rel in releases:
    if rel.get("tag_name") == tag:
        draft = "true" if rel.get("draft") else "false"
        print(f"{rel.get('id', '')}|{draft}")
        break
PY
)"
  rm -f "$list_file" "$list_err"

  if [ -n "$draft_match" ]; then
    RELEASE_EXISTS="true"
    EXISTING_RELEASE_ID="${draft_match%%|*}"
    EXISTING_IS_DRAFT="${draft_match##*|}"
  fi
}

upload_assets_with_retry() {
  local -a files=("$@")
  local attempt=1
  while [ "$attempt" -le "$UPLOAD_MAX_ATTEMPTS" ]; do
    echo "Uploading ${#files[@]} verified assets to release '${RELEASE_TAG}' (attempt ${attempt}/${UPLOAD_MAX_ATTEMPTS}, safe replace via --clobber)..."
    if gh release upload "$RELEASE_TAG" "${files[@]}" --clobber --repo "$GITHUB_REPOSITORY"; then
      return 0
    fi
    if [ "$attempt" -lt "$UPLOAD_MAX_ATTEMPTS" ]; then
      echo "WARNING: Asset upload attempt ${attempt} failed. Retrying in ${UPLOAD_RETRY_DELAY_SECONDS}s..." >&2
      if [ "$UPLOAD_RETRY_DELAY_SECONDS" -gt 0 ]; then
        sleep "$UPLOAD_RETRY_DELAY_SECONDS"
      fi
    fi
    attempt=$((attempt + 1))
  done
  echo "ERROR: Failed to upload release assets after ${UPLOAD_MAX_ATTEMPTS} attempts." >&2
  exit 1
}

cmd_publish() {
  require_env GH_TOKEN
  require_env GITHUB_REPOSITORY
  require_env RELEASE_TAG
  require_env IS_PRERELEASE
  require_env COMMIT_SHA
  require_env APK_NAME
  require_env AAB_NAME
  require_env SETUP_EXE
  require_env MSIX_NAME
  require_env PORTABLE_ZIP

  if [[ ! "$RELEASE_TAG" =~ $SEMVER_TAG_REGEX ]]; then
    echo "ERROR: Release tag '$RELEASE_TAG' does not match semantic version format." >&2
    exit 1
  fi

  if [ ! -f "$NOTES_FILE" ] || [ ! -s "$NOTES_FILE" ]; then
    echo "ERROR: Release notes file '$NOTES_FILE' is missing or empty." >&2
    exit 1
  fi

  local -a expected_names=(
    "$APK_NAME"
    "$AAB_NAME"
    "$SETUP_EXE"
    "$MSIX_NAME"
    "$PORTABLE_ZIP"
    "SHA256SUMS.txt"
  )

  local -a bundle_paths=()
  local name path
  for name in "${expected_names[@]}"; do
    path="${BUNDLE_DIR}/${name}"
    if [ ! -f "$path" ] || [ ! -s "$path" ]; then
      echo "ERROR: Expected staged asset is missing or empty: $path" >&2
      exit 1
    fi
    bundle_paths+=("$path")
  done

  # Re-verify checksums right before publishing
  (
    cd "$BUNDLE_DIR"
    sha256sum -c SHA256SUMS.txt >/dev/null
  )

  # Step 1: Detect whether release already exists (never deleting existing release or tag)
  detect_existing_release

  local prerelease_bool="false"
  local latest_bool="true"
  if [ "$IS_PRERELEASE" = "true" ]; then
    prerelease_bool="true"
    latest_bool="false"
  fi

  local release_action=""
  if [ "$RELEASE_EXISTS" = "true" ]; then
    echo "Existing GitHub Release '${RELEASE_TAG}' found (id=${EXISTING_RELEASE_ID}, draft=${EXISTING_IS_DRAFT})."
    echo "Updating release metadata in place without deleting the release or tag..."
    gh release edit "$RELEASE_TAG" \
      --repo "$GITHUB_REPOSITORY" \
      --title "PaperPilot ${RELEASE_TAG}" \
      --notes-file "$NOTES_FILE" \
      --draft=false \
      --prerelease="$prerelease_bool" \
      --latest="$latest_bool"
    release_action="updated"
  else
    echo "GitHub Release '${RELEASE_TAG}' does not exist yet. Creating new release at commit '${COMMIT_SHA}'..."
    local -a create_args=(
      release create "$RELEASE_TAG"
      --repo "$GITHUB_REPOSITORY"
      --target "$COMMIT_SHA"
      --title "PaperPilot ${RELEASE_TAG}"
      --notes-file "$NOTES_FILE"
    )
    if [ "$prerelease_bool" = "true" ]; then
      create_args+=(--prerelease)
    else
      create_args+=(--latest)
    fi
    gh "${create_args[@]}"
    release_action="created"
  fi

  # Step 2: Safely upload / replace all 6 verified assets using --clobber
  upload_assets_with_retry "${bundle_paths[@]}"

  # Step 3: Verify every expected asset is present on GitHub with exact matching byte size
  local release_json_file
  release_json_file="$(mktemp)"
  gh release view "$RELEASE_TAG" \
    --repo "$GITHUB_REPOSITORY" \
    --json url,tagName,isPrerelease,isDraft,assets >"$release_json_file"

  local version="${RELEASE_TAG#v}"
  local verify_result
  verify_result="$(python3 - "$release_json_file" "$BUNDLE_DIR" "$version" \
    "$APK_NAME" "$AAB_NAME" "$SETUP_EXE" "$MSIX_NAME" "$PORTABLE_ZIP" "SHA256SUMS.txt" <<'PY'
import json, os, sys

json_path, bundle_dir, version = sys.argv[1], sys.argv[2], sys.argv[3]
expected_names = sys.argv[4:]

with open(json_path, "r", encoding="utf-8") as fh:
    rel = json.load(fh)

if rel.get("isDraft"):
    sys.stderr.write("ERROR: Published release is unexpectedly still in draft state.\n")
    raise SystemExit(1)

remote_assets = {a["name"]: int(a.get("size", -1)) for a in rel.get("assets", [])}
missing = []
size_mismatches = []

for name in expected_names:
    local_size = os.path.getsize(os.path.join(bundle_dir, name))
    if name not in remote_assets:
        missing.append(name)
    elif remote_assets[name] != local_size:
        size_mismatches.append(f"{name} (remote={remote_assets[name]}, local={local_size})")

if missing:
    sys.stderr.write("ERROR: Missing expected assets on GitHub Release: " + ", ".join(missing) + "\n")
    raise SystemExit(1)
if size_mismatches:
    sys.stderr.write("ERROR: Asset size mismatch on GitHub Release: " + ", ".join(size_mismatches) + "\n")
    raise SystemExit(1)

# Known alternate signing-mode filenames for the exact same version only.
# Cleaned up ONLY after all 6 new assets have been verified on the release.
known_variants = {
    f"PaperPilot-{version}-android-universal-release.apk",
    f"PaperPilot-{version}-android-universal.apk",
    f"PaperPilot-{version}-android-release.aab",
    f"PaperPilot-{version}-android-debug-signed.aab",
    f"PaperPilot-{version}-win-x64.msix",
    f"PaperPilot-{version}-win-x64-unsigned.msix",
}
superseded = sorted(name for name in remote_assets if name in known_variants and name not in expected_names)

url = rel.get("url", "")
print(f"URL={url}")
print(f"COUNT={len(remote_assets)}")
for s in superseded:
    print(f"SUPERSEDED={s}")
PY
)"
  rm -f "$release_json_file"

  local release_url=""
  local asset_count=0
  local -a superseded_assets=()
  local line
  while IFS= read -r line; do
    case "$line" in
      URL=*) release_url="${line#URL=}" ;;
      COUNT=*) asset_count="${line#COUNT=}" ;;
      SUPERSEDED=*) superseded_assets+=("${line#SUPERSEDED=}") ;;
    esac
  done <<< "$verify_result"

  # Step 4: Clean up superseded same-version signing-variant assets (if any) AFTER verification
  local removed_superseded=0
  if [ "${#superseded_assets[@]}" -gt 0 ]; then
    local old_asset
    for old_asset in "${superseded_assets[@]}"; do
      echo "Removing superseded same-version signing-variant asset '${old_asset}' (replaced by verified new package)..."
      gh release delete-asset "$RELEASE_TAG" "$old_asset" --yes --repo "$GITHUB_REPOSITORY"
      removed_superseded=$((removed_superseded + 1))
    done
    # Re-fetch final asset count after cleanup
    asset_count="$(gh release view "$RELEASE_TAG" --repo "$GITHUB_REPOSITORY" --json assets | python3 -c 'import json,sys; print(len(json.load(sys.stdin).get("assets", [])))')"
  fi

  echo "Successfully ${release_action} GitHub Release '${RELEASE_TAG}' (${release_url}) with ${asset_count} verified assets."

  if [ -n "${GITHUB_OUTPUT:-}" ]; then
    {
      echo "release_action=${release_action}"
      echo "release_url=${release_url}"
      echo "asset_count=${asset_count}"
      echo "removed_superseded=${removed_superseded}"
    } >> "$GITHUB_OUTPUT"
  fi

  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    {
      echo "## GitHub Release Published (${release_action})"
      echo "- **Action:** \`${release_action}\` (existing releases and tags are preserved)"
      echo "- **Tag:** \`${RELEASE_TAG}\`"
      echo "- **Prerelease:** \`${prerelease_bool}\`"
      echo "- **Verified Assets Attached:** ${asset_count}"
      if [ "$removed_superseded" -gt 0 ]; then
        echo "- **Superseded Signing Variants Cleaned Up:** ${removed_superseded}"
      fi
      echo "- **Release URL:** ${release_url}"
    } >> "$GITHUB_STEP_SUMMARY"
  fi
}

case "$MODE" in
  verify)
    cmd_verify
    ;;
  publish)
    cmd_publish
    ;;
  *)
    echo "ERROR: Unknown subcommand '$MODE'. Expected 'verify' or 'publish'." >&2
    exit 1
    ;;
esac
