#!/usr/bin/env bash
set -euo pipefail

# Idempotent, verifiable GitHub Release publisher for PaperPilot.
# Uses GitHub Releases directly (draft -> upload -> verify -> publish) so release
# builds consume 0 MB of GitHub Actions temporary artifact storage quota.
#
# Subcommands:
#   ensure          - Ensure GitHub Release exists (creates Draft if missing; never deletes existing release/tag)
#   upload-platform - Upload verified platform assets to the GitHub Release via --clobber with retries
#   finalize        - Verify all 5 binary assets + combined SHA256SUMS.txt on GitHub, compose notes,
#                     publish/update release in place, and clean temporary helper/superseded assets
#   verify          - Standalone local bundle verification (for build-only / legacy verification)
#   publish         - Standalone local bundle publish (backward-compatible)

MODE="${1:-}"
if [ -z "$MODE" ]; then
  echo "Usage: $0 <ensure|upload-platform|finalize|verify|publish>" >&2
  exit 1
fi
shift || true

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
  gh api --paginate "repos/${GITHUB_REPOSITORY}/releases?per_page=100" >"$list_file" 2>"$list_err"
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
raw = open(sys.argv[1], "r", encoding="utf-8").read().strip()
tag = sys.argv[2]
releases = []
if raw:
    dec = json.JSONDecoder()
    idx = 0
    while idx < len(raw):
        while idx < len(raw) and raw[idx].isspace():
            idx += 1
        if idx >= len(raw):
            break
        obj, end = dec.raw_decode(raw, idx)
        if isinstance(obj, list):
            releases.extend(obj)
        idx = end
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
    echo "Uploading ${#files[@]} verified asset(s) to GitHub Release '${RELEASE_TAG}' (attempt ${attempt}/${UPLOAD_MAX_ATTEMPTS}, safe replace via --clobber)..."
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

cmd_ensure() {
  require_env GH_TOKEN
  require_env GITHUB_REPOSITORY
  require_env RELEASE_TAG
  require_env IS_PRERELEASE
  require_env COMMIT_SHA

  if [[ ! "$RELEASE_TAG" =~ $SEMVER_TAG_REGEX ]]; then
    echo "ERROR: Release tag '$RELEASE_TAG' does not match semantic version format." >&2
    exit 1
  fi

  detect_existing_release

  local created_draft="false"
  if [ "$RELEASE_EXISTS" = "true" ]; then
    echo "Existing GitHub Release '${RELEASE_TAG}' found (id=${EXISTING_RELEASE_ID}, draft=${EXISTING_IS_DRAFT}). Preserving release and tag in place."
  else
    echo "Creating draft GitHub Release '${RELEASE_TAG}' at commit '${COMMIT_SHA}' for direct verified asset staging..."
    local -a create_args=(
      release create "$RELEASE_TAG"
      --repo "$GITHUB_REPOSITORY"
      --target "$COMMIT_SHA"
      --title "PaperPilot ${RELEASE_TAG}"
      --notes "Build in progress for commit \`${COMMIT_SHA}\`. Verified Android and Windows packages are being staged."
      --draft
    )
    if [ "$IS_PRERELEASE" = "true" ]; then
      create_args+=(--prerelease)
    fi
    gh "${create_args[@]}"
    created_draft="true"
  fi

  if [ -n "${GITHUB_OUTPUT:-}" ]; then
    {
      echo "release_existed=${RELEASE_EXISTS}"
      echo "created_draft=${created_draft}"
    } >> "$GITHUB_OUTPUT"
  fi
}

cmd_upload_platform() {
  require_env GH_TOKEN
  require_env GITHUB_REPOSITORY
  require_env RELEASE_TAG

  if [ "$#" -lt 1 ]; then
    echo "ERROR: upload-platform requires at least one file path argument." >&2
    exit 1
  fi

  local -a files=("$@")
  local f
  for f in "${files[@]}"; do
    if [ ! -f "$f" ] || [ ! -s "$f" ]; then
      echo "ERROR: Cannot upload missing or empty asset: $f" >&2
      exit 1
    fi
  done

  upload_assets_with_retry "${files[@]}"

  # Confirm every uploaded file is visible on the release with matching byte size
  local release_json_file
  release_json_file="$(mktemp)"
  gh release view "$RELEASE_TAG" \
    --repo "$GITHUB_REPOSITORY" \
    --json assets >"$release_json_file"

  python3 - "$release_json_file" "${files[@]}" <<'PY'
import json, os, sys
json_path = sys.argv[1]
files = sys.argv[2:]
with open(json_path, "r", encoding="utf-8") as fh:
    rel = json.load(fh)
remote = {a["name"]: int(a.get("size", -1)) for a in rel.get("assets", [])}
for f in files:
    name = os.path.basename(f)
    local_sz = os.path.getsize(f)
    if name not in remote:
        raise SystemExit(f"ERROR: Uploaded asset '{name}' not found on GitHub Release.")
    if remote[name] != local_sz:
        raise SystemExit(f"ERROR: Uploaded asset '{name}' size mismatch (remote={remote[name]}, local={local_sz}).")
print(f"Verified {len(files)} uploaded asset(s) on GitHub Release.")
PY
  rm -f "$release_json_file"
}

cmd_finalize() {
  require_env GH_TOKEN
  require_env GITHUB_REPOSITORY
  require_env RELEASE_TAG
  require_env IS_PRERELEASE
  require_env COMMIT_SHA
  require_env APK_NAME
  require_env APK_BYTES
  require_env AAB_NAME
  require_env AAB_BYTES
  require_env SETUP_EXE
  require_env SETUP_EXE_BYTES
  require_env MSIX_NAME
  require_env MSIX_BYTES
  require_env PORTABLE_ZIP
  require_env PORTABLE_ZIP_BYTES
  require_env ANDROID_SIGNING
  require_env WINDOWS_SIGNED
  require_env RUN_URL

  if [[ ! "$RELEASE_TAG" =~ $SEMVER_TAG_REGEX ]]; then
    echo "ERROR: Release tag '$RELEASE_TAG' does not match semantic version format." >&2
    exit 1
  fi

  validate_safe_filename "APK" "$APK_NAME"
  validate_safe_filename "AAB" "$AAB_NAME"
  validate_safe_filename "Setup EXE" "$SETUP_EXE"
  validate_safe_filename "MSIX" "$MSIX_NAME"
  validate_safe_filename "Portable ZIP" "$PORTABLE_ZIP"

  detect_existing_release
  if [ "$RELEASE_EXISTS" != "true" ]; then
    echo "ERROR: Expected GitHub Release '${RELEASE_TAG}' to exist before finalize." >&2
    exit 1
  fi

  # Download only the tiny SHA-256 checksum manifests (a few hundred bytes) to build unified SHA256SUMS.txt
  local work_dir
  work_dir="$(mktemp -d)"
  trap 'rm -rf "$work_dir"' RETURN

  gh release download "$RELEASE_TAG" \
    --repo "$GITHUB_REPOSITORY" \
    --pattern "SHA256SUMS-android.txt" \
    --pattern "SHA256SUMS-windows.txt" \
    --dir "$work_dir" \
    --clobber

  if [ ! -s "${work_dir}/SHA256SUMS-android.txt" ] || [ ! -s "${work_dir}/SHA256SUMS-windows.txt" ]; then
    echo "ERROR: Platform checksum manifests (SHA256SUMS-android.txt / SHA256SUMS-windows.txt) missing from release." >&2
    exit 1
  fi

  cat "${work_dir}/SHA256SUMS-android.txt" "${work_dir}/SHA256SUMS-windows.txt" | tr -d '\r' | awk 'NF' > "${work_dir}/SHA256SUMS.txt"

  # Ensure all 5 expected package names are listed in unified SHA256SUMS.txt
  local pkg
  for pkg in "$APK_NAME" "$AAB_NAME" "$SETUP_EXE" "$MSIX_NAME" "$PORTABLE_ZIP"; do
    if ! grep -Fq "  ${pkg}" "${work_dir}/SHA256SUMS.txt"; then
      echo "ERROR: Unified SHA256SUMS.txt is missing checksum entry for '${pkg}'." >&2
      exit 1
    fi
  done

  # Upload unified SHA256SUMS.txt via --clobber
  upload_assets_with_retry "${work_dir}/SHA256SUMS.txt"
  local sha_bytes
  sha_bytes="$(file_size_bytes "${work_dir}/SHA256SUMS.txt")"

  # Verify all 6 required assets exist on GitHub Release with exact expected byte sizes
  local release_json_file
  release_json_file="$(mktemp)"
  gh release view "$RELEASE_TAG" \
    --repo "$GITHUB_REPOSITORY" \
    --json url,tagName,isPrerelease,isDraft,assets >"$release_json_file"

  local version="${RELEASE_TAG#v}"
  local verify_result
  verify_result="$(python3 - "$release_json_file" "$version" "$MIN_ASSET_BYTES" \
    "${APK_NAME}=${APK_BYTES}" \
    "${AAB_NAME}=${AAB_BYTES}" \
    "${SETUP_EXE}=${SETUP_EXE_BYTES}" \
    "${MSIX_NAME}=${MSIX_BYTES}" \
    "${PORTABLE_ZIP}=${PORTABLE_ZIP_BYTES}" \
    "SHA256SUMS.txt=${sha_bytes}" <<'PY'
import json, sys

json_path, version, min_bin_bytes = sys.argv[1], sys.argv[2], int(sys.argv[3])
expected = {}
for item in sys.argv[4:]:
    name, sz = item.rsplit("=", 1)
    expected[name] = int(sz)

with open(json_path, "r", encoding="utf-8") as fh:
    rel = json.load(fh)

remote = {a["name"]: int(a.get("size", -1)) for a in rel.get("assets", [])}
missing = []
mismatches = []
for name, exp_sz in expected.items():
    if name not in remote:
        missing.append(name)
    elif remote[name] != exp_sz:
        mismatches.append(f"{name} (remote={remote[name]}, expected={exp_sz})")
    elif name != "SHA256SUMS.txt" and exp_sz < min_bin_bytes:
        mismatches.append(f"{name} unexpectedly small ({exp_sz} bytes < {min_bin_bytes})")

if missing:
    sys.stderr.write("ERROR: Missing expected assets on GitHub Release: " + ", ".join(missing) + "\n")
    raise SystemExit(1)
if mismatches:
    sys.stderr.write("ERROR: Asset verification failed: " + ", ".join(mismatches) + "\n")
    raise SystemExit(1)

known_variants = {
    f"PaperPilot-{version}-android-universal-release.apk",
    f"PaperPilot-{version}-android-universal.apk",
    f"PaperPilot-{version}-android-release.aab",
    f"PaperPilot-{version}-android-debug-signed.aab",
    f"PaperPilot-{version}-win-x64.msix",
    f"PaperPilot-{version}-win-x64-unsigned.msix",
}
cleanup_candidates = sorted(
    name for name in remote
    if (name in known_variants and name not in expected) or name in ("SHA256SUMS-android.txt", "SHA256SUMS-windows.txt")
)

def fmt_mb(n):
    return f"{n / (1024 * 1024):.1f} MB"

print(f"APK_SIZE={fmt_mb(expected[sys.argv[4].rsplit('=',1)[0]])}")
print(f"AAB_SIZE={fmt_mb(expected[sys.argv[5].rsplit('=',1)[0]])}")
print(f"EXE_SIZE={fmt_mb(expected[sys.argv[6].rsplit('=',1)[0]])}")
print(f"MSIX_SIZE={fmt_mb(expected[sys.argv[7].rsplit('=',1)[0]])}")
print(f"ZIP_SIZE={fmt_mb(expected[sys.argv[8].rsplit('=',1)[0]])}")
for c in cleanup_candidates:
    print(f"CLEANUP={c}")
PY
)"
  rm -f "$release_json_file"

  local apk_size="" aab_size="" exe_size="" msix_size="" zip_size=""
  local -a cleanup_assets=()
  local line
  while IFS= read -r line; do
    case "$line" in
      APK_SIZE=*) apk_size="${line#APK_SIZE=}" ;;
      AAB_SIZE=*) aab_size="${line#AAB_SIZE=}" ;;
      EXE_SIZE=*) exe_size="${line#EXE_SIZE=}" ;;
      MSIX_SIZE=*) msix_size="${line#MSIX_SIZE=}" ;;
      ZIP_SIZE=*) zip_size="${line#ZIP_SIZE=}" ;;
      CLEANUP=*) cleanup_assets+=("${line#CLEANUP=}") ;;
    esac
  done <<< "$verify_result"

  # Compose final release notes
  local channel="Production Release"
  local prerelease_bool="false"
  local latest_bool="true"
  if [ "$IS_PRERELEASE" = "true" ]; then
    channel="Automated Main Branch Prerelease"
    prerelease_bool="true"
    latest_bool="false"
  fi

  {
    echo "## PaperPilot ${RELEASE_TAG}"
    echo ""
    echo "**One Workspace. Every PDF Tool.**"
    echo ""
    echo "- **Release Channel:** ${channel}"
    echo "- **Commit:** \`${COMMIT_SHA}\`"
    echo "- **Workflow Run:** [View Build & Test Logs](${RUN_URL})"
    echo ""
    echo "### Verified Application Packages"
    echo "| Platform | Package | Signing Status | Size |"
    echo "| --- | --- | --- | --- |"
    echo "| Android (APK) | \`${APK_NAME}\` | \`${ANDROID_SIGNING}\` | ${apk_size} |"
    echo "| Android (AAB) | \`${AAB_NAME}\` | \`${ANDROID_SIGNING}\` | ${aab_size} |"
    echo "| Windows x64 (Installer EXE) | \`${SETUP_EXE}\` | Signed: \`${WINDOWS_SIGNED}\` | ${exe_size} |"
    echo "| Windows x64 (MSIX Package) | \`${MSIX_NAME}\` | Signed: \`${WINDOWS_SIGNED}\` | ${msix_size} |"
    echo "| Windows x64 (Portable ZIP) | \`${PORTABLE_ZIP}\` | Self-Contained | ${zip_size} |"
    echo ""
    if [ "$ANDROID_SIGNING" != "release-signed" ]; then
      echo "> **Android Signing Notice:** These Android packages are **debug-signed** (not Play Store production-signed) because \`RELEASE_KEYSTORE_BASE64\`, \`STORE_PASSWORD\`, and \`KEY_PASSWORD\` repository secrets are not configured."
      echo ""
    fi
    if [ "$WINDOWS_SIGNED" != "true" ]; then
      echo "> **Windows Signing Notice:** The Windows Setup EXE and MSIX package are **unsigned** because \`WINDOWS_CERT_PFX_BASE64\` and \`WINDOWS_CERT_PASSWORD\` repository secrets are not configured."
      echo ""
    fi
    echo "### SHA-256 Checksums"
    echo '```text'
    cat "${work_dir}/SHA256SUMS.txt"
    echo '```'
  } > "$NOTES_FILE"

  # Publish (if draft) or update existing release in place — never deletes release or tag
  gh release edit "$RELEASE_TAG" \
    --repo "$GITHUB_REPOSITORY" \
    --title "PaperPilot ${RELEASE_TAG}" \
    --notes-file "$NOTES_FILE" \
    --draft=false \
    --prerelease="$prerelease_bool" \
    --latest="$latest_bool"

  # Remove temporary per-platform checksum files and superseded same-version signing variants AFTER publish
  local removed_count=0
  if [ "${#cleanup_assets[@]}" -gt 0 ]; then
    local old_asset
    for old_asset in "${cleanup_assets[@]}"; do
      echo "Cleaning up temporary/superseded asset '${old_asset}'..."
      if gh release delete-asset "$RELEASE_TAG" "$old_asset" --yes --repo "$GITHUB_REPOSITORY"; then
        removed_count=$((removed_count + 1))
      fi
    done
  fi

  local final_meta release_url asset_count
  final_meta="$(gh release view "$RELEASE_TAG" --repo "$GITHUB_REPOSITORY" --json url,isDraft,assets)"
  release_url="$(python3 -c 'import json,sys; d=json.loads(sys.argv[1]); assert not d.get("isDraft"), "Release still draft!"; print(d.get("url",""))' "$final_meta")"
  asset_count="$(python3 -c 'import json,sys; print(len(json.loads(sys.argv[1]).get("assets", [])))' "$final_meta")"

  local release_action="updated"
  if [ "${CREATED_DRAFT:-false}" = "true" ]; then
    release_action="created"
  fi

  echo "Successfully ${release_action} GitHub Release '${RELEASE_TAG}' (${release_url}) with ${asset_count} verified assets."

  if [ -n "${GITHUB_OUTPUT:-}" ]; then
    {
      echo "release_action=${release_action}"
      echo "release_url=${release_url}"
      echo "asset_count=${asset_count}"
    } >> "$GITHUB_OUTPUT"
  fi

  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    {
      echo "## GitHub Release Published (${release_action})"
      echo "- **Tag:** \`${RELEASE_TAG}\` (existing releases and tags are always preserved)"
      echo "- **Prerelease:** \`${prerelease_bool}\`"
      echo "- **Verified Assets Attached:** ${asset_count}"
      echo "- **Actions Artifact Storage Used:** 0 MB (direct GitHub Release staging)"
      echo "- **Release URL:** ${release_url}"
    } >> "$GITHUB_STEP_SUMMARY"
  fi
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

  unzip -tq "$apk_file" >/dev/null
  local apk_entries
  apk_entries="$(unzip -Z1 "$apk_file")"
  grep -qx "AndroidManifest.xml" <<< "$apk_entries" || { echo "ERROR: APK missing AndroidManifest.xml." >&2; exit 1; }
  grep -qE '^classes[0-9]*\.dex$' <<< "$apk_entries" || { echo "ERROR: APK missing DEX bytecode." >&2; exit 1; }

  unzip -tq "$aab_file" >/dev/null
  local aab_entries
  aab_entries="$(unzip -Z1 "$aab_file")"
  grep -qx "BundleConfig.pb" <<< "$aab_entries" || { echo "ERROR: AAB missing BundleConfig.pb." >&2; exit 1; }

  unzip -tq "$msix_file" >/dev/null
  local msix_entries
  msix_entries="$(unzip -Z1 "$msix_file")"
  grep -qE '(^|/)AppxManifest\.xml$' <<< "$msix_entries" || { echo "ERROR: MSIX missing AppxManifest.xml." >&2; exit 1; }

  unzip -tq "$zip_file" >/dev/null
  local zip_entries
  zip_entries="$(unzip -Z1 "$zip_file")"
  grep -qE '(^|/)PaperPilot\.exe$' <<< "$zip_entries" || { echo "ERROR: Portable ZIP missing PaperPilot.exe." >&2; exit 1; }

  local magic
  magic="$(head -c 2 "$exe_file" | tr -d '\0')"
  if [ "$magic" != "MZ" ]; then
    echo "ERROR: Windows Setup EXE '$exe_file' does not have a valid PE/MZ header." >&2
    exit 1
  fi

  rm -rf "$BUNDLE_DIR"
  mkdir -p "$BUNDLE_DIR"
  cp "$apk_file" "$aab_file" "$exe_file" "$msix_file" "$zip_file" "${BUNDLE_DIR}/"

  if find "$BUNDLE_DIR" -type f \( -name '*.xml' -o -name '*.html' \) | grep -q .; then
    echo "ERROR: Test or diagnostic report files detected in '${BUNDLE_DIR}'." >&2
    exit 1
  fi

  (
    cd "$BUNDLE_DIR"
    LC_ALL=C sha256sum "$APK_NAME" "$AAB_NAME" "$SETUP_EXE" "$MSIX_NAME" "$PORTABLE_ZIP" > SHA256SUMS.txt
    sha256sum -c SHA256SUMS.txt >/dev/null
  )

  echo "Verified and staged all 5 binary assets + SHA256SUMS.txt for release '${RELEASE_TAG}'."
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

  if [ ! -f "$NOTES_FILE" ] || [ ! -s "$NOTES_FILE" ]; then
    echo "ERROR: Release notes file '$NOTES_FILE' is missing or empty." >&2
    exit 1
  fi

  local -a expected_names=("$APK_NAME" "$AAB_NAME" "$SETUP_EXE" "$MSIX_NAME" "$PORTABLE_ZIP" "SHA256SUMS.txt")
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

  detect_existing_release

  local prerelease_bool="false"
  local latest_bool="true"
  if [ "$IS_PRERELEASE" = "true" ]; then
    prerelease_bool="true"
    latest_bool="false"
  fi

  if [ "$RELEASE_EXISTS" = "true" ]; then
    gh release edit "$RELEASE_TAG" \
      --repo "$GITHUB_REPOSITORY" \
      --title "PaperPilot ${RELEASE_TAG}" \
      --notes-file "$NOTES_FILE" \
      --draft=false \
      --prerelease="$prerelease_bool" \
      --latest="$latest_bool"
  else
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
  fi

  upload_assets_with_retry "${bundle_paths[@]}"
}

case "$MODE" in
  ensure)
    cmd_ensure
    ;;
  upload-platform)
    cmd_upload_platform "$@"
    ;;
  finalize)
    cmd_finalize
    ;;
  verify)
    cmd_verify
    ;;
  publish)
    cmd_publish
    ;;
  *)
    echo "ERROR: Unknown subcommand '$MODE'. Expected ensure|upload-platform|finalize|verify|publish." >&2
    exit 1
    ;;
esac
