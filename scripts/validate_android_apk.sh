#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -lt 1 ]; then
  echo "Usage: $0 <path-to-apk> [--require-release]" >&2
  exit 1
fi

APK_PATH="$1"
REQUIRE_RELEASE="false"
if [ "${2:-}" = "--require-release" ]; then
  REQUIRE_RELEASE="true"
fi

if [ ! -s "$APK_PATH" ]; then
  echo "ERROR: APK does not exist or is empty: $APK_PATH" >&2
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_ROOT" ] || [ ! -d "$SDK_ROOT/build-tools" ]; then
  echo "ERROR: Android SDK build-tools not found (ANDROID_HOME / ANDROID_SDK_ROOT not set)." >&2
  exit 1
fi

BUILD_TOOLS=$(ls -d "$SDK_ROOT"/build-tools/* 2>/dev/null | sort -V | tail -n 1)
AAPT2="$BUILD_TOOLS/aapt2"
APKSIGNER="$BUILD_TOOLS/apksigner"
ZIPALIGN="$BUILD_TOOLS/zipalign"

for bin in "$AAPT2" "$APKSIGNER" "$ZIPALIGN"; do
  if [ ! -x "$bin" ]; then
    echo "ERROR: Required Android build tool not executable: $bin" >&2
    exit 1
  fi
done

echo "=== Validating APK: $APK_PATH (build-tools: $(basename "$BUILD_TOOLS")) ==="

# 1. ZIP integrity
unzip -tq "$APK_PATH"
echo "[PASS] ZIP archive integrity verified."

# 2. 4-byte resource + 16KB native library page alignment (Android 15 / API 35+)
"$ZIPALIGN" -c -P 16 4 "$APK_PATH" >/dev/null
echo "[PASS] zipalign 4-byte + 16KB page alignment verified."

# 3. Cryptographic APK signature verification (v2 + v3 required for API 24..35)
VERIFY_OUT=$("$APKSIGNER" verify --verbose --print-certs --min-sdk-version 24 --max-sdk-version 35 "$APK_PATH")
echo "$VERIFY_OUT"
echo "$VERIFY_OUT" | grep -q "Verified using v2 scheme (APK Signature Scheme v2): true" || { echo "ERROR: APK missing v2 signature scheme." >&2; exit 1; }
echo "$VERIFY_OUT" | grep -q "Verified using v3 scheme (APK Signature Scheme v3): true" || { echo "ERROR: APK missing v3 signature scheme." >&2; exit 1; }
echo "[PASS] APK signature verified across v2 and v3 schemes (API 24..35)."

# 4. Badging checks: package name, versionCode, minSdk, targetSdk, arm64-v8a, launchable activity
BADGING=$("$AAPT2" dump badging "$APK_PATH")
echo "$BADGING" | grep -q "package: name='com.aistudio.paperpilot.vkmrqx'" || { echo "ERROR: Unexpected package name." >&2; exit 1; }
echo "$BADGING" | grep -q "launchable-activity: name='com.example.MainActivity'" || { echo "ERROR: Missing launchable MainActivity." >&2; exit 1; }
echo "$BADGING" | grep -q "native-code:.*'arm64-v8a'" || { echo "ERROR: APK missing arm64-v8a native library support." >&2; exit 1; }

MIN_SDK=$(echo "$BADGING" | sed -n "s/^minSdkVersion:'\([0-9]\+\)'/\1/p" | head -n 1)
TARGET_SDK=$(echo "$BADGING" | sed -n "s/^targetSdkVersion:'\([0-9]\+\)'/\1/p" | head -n 1)
VERSION_CODE=$(echo "$BADGING" | sed -n "s/.*versionCode='\([0-9]\+\)'.*/\1/p" | head -n 1)
VERSION_NAME=$(echo "$BADGING" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -n 1)

if [ -z "$MIN_SDK" ] || [ "$MIN_SDK" -gt 35 ]; then
  echo "ERROR: minSdkVersion ($MIN_SDK) does not support Android 15 (API 35)." >&2
  exit 1
fi
if [ -z "$TARGET_SDK" ] || [ "$TARGET_SDK" -lt 24 ]; then
  echo "ERROR: targetSdkVersion ($TARGET_SDK) would be blocked by Android 15 low-target-SDK enforcement." >&2
  exit 1
fi
if [ -z "$VERSION_CODE" ] || [ "$VERSION_CODE" -lt 1 ]; then
  echo "ERROR: Invalid versionCode ($VERSION_CODE)." >&2
  exit 1
fi
echo "[PASS] Package com.aistudio.paperpilot.vkmrqx v${VERSION_NAME} (code ${VERSION_CODE}), minSdk=${MIN_SDK}, targetSdk=${TARGET_SDK}, ABI includes arm64-v8a."

# 5. Merged manifest checks (testOnly, debuggable for release, exported on intent-filters)
XMLTREE=$("$AAPT2" dump xmltree "$APK_PATH" --file AndroidManifest.xml)
if echo "$XMLTREE" | grep -q 'android:testOnly.*=true'; then
  echo "ERROR: APK has android:testOnly=true and cannot be installed normally on Android devices." >&2
  exit 1
fi
if [ "$REQUIRE_RELEASE" = "true" ] && echo "$XMLTREE" | grep -q 'android:debuggable.*=true'; then
  echo "ERROR: Release APK unexpectedly has android:debuggable=true." >&2
  exit 1
fi

python3 - "$APK_PATH" "$AAPT2" <<'PY'
import re, struct, subprocess, sys, zipfile

apk_path, aapt2_path = sys.argv[1], sys.argv[2]

# A. Validate every manifest component with an intent-filter declares android:exported (Android 12-15 rule)
xmltree = subprocess.check_output([aapt2_path, "dump", "xmltree", apk_path, "--file", "AndroidManifest.xml"], text=True)
comp = None
exported = None
has_filter = False
depth_comp = None
missing_exported = []

def check_comp():
    if comp and has_filter and exported is None:
        missing_exported.append(comp)

for line in xmltree.splitlines():
    m = re.match(r'^(\s*)E: (\S+)', line)
    if m:
        indent, tag = len(m.group(1)), m.group(2)
        if tag in ("activity", "activity-alias", "service", "receiver", "provider"):
            check_comp()
            comp = tag
            exported = None
            has_filter = False
            depth_comp = indent
        elif tag == "intent-filter" and comp is not None and indent > depth_comp:
            has_filter = True
    elif comp is not None:
        m2 = re.match(r'^(\s*)A: .*?android:name\([^)]+\)="([^"]+)"', line)
        if m2 and len(m2.group(1)) == depth_comp + 2 and ":" not in comp:
            comp = f"{comp}:{m2.group(2)}"
        m3 = re.match(r'^(\s*)A: .*?android:exported\([^)]+\)=(true|false)', line)
        if m3 and len(m3.group(1)) == depth_comp + 2:
            exported = m3.group(2)
check_comp()

if missing_exported:
    raise SystemExit(f"ERROR: Components with intent-filter missing android:exported: {missing_exported}")

# B. Validate arm64-v8a ELF 16KB PT_LOAD alignment and uncompressed 16KB ZIP offset alignment
arm64_count = 0
with zipfile.ZipFile(apk_path) as zf, open(apk_path, "rb") as raw:
    for info in zf.infolist():
        if info.filename.startswith("lib/arm64-v8a/") and info.filename.endswith(".so"):
            arm64_count += 1
            if info.compress_type != 0:
                raise SystemExit(f"ERROR: {info.filename} is compressed; uncompressed 16KB-aligned storage required.")
            raw.seek(info.header_offset)
            lh = raw.read(30)
            fn_len = int.from_bytes(lh[26:28], "little")
            ex_len = int.from_bytes(lh[28:30], "little")
            data_off = info.header_offset + 30 + fn_len + ex_len
            if data_off % 16384 != 0:
                raise SystemExit(f"ERROR: {info.filename} data offset {data_off} is not 16KB aligned.")
            data = zf.read(info.filename)
            if data[:4] != b"\x7fELF" or data[4] != 2:
                raise SystemExit(f"ERROR: {info.filename} is not a valid 64-bit ELF library.")
            e_phoff = struct.unpack_from("<Q", data, 32)[0]
            e_phentsize, e_phnum = struct.unpack_from("<HH", data, 54)
            for i in range(e_phnum):
                off = e_phoff + i * e_phentsize
                p_type = struct.unpack_from("<I", data, off)[0]
                if p_type == 1:  # PT_LOAD
                    p_align = struct.unpack_from("<Q", data, off + 48)[0]
                    if p_align < 0x4000:
                        raise SystemExit(f"ERROR: {info.filename} PT_LOAD align {hex(p_align)} < 16KB (0x4000).")
        elif info.filename == "resources.arsc":
            if info.compress_type != 0:
                raise SystemExit("ERROR: resources.arsc must be stored uncompressed (Android 11+ requirement).")
            raw.seek(info.header_offset)
            lh = raw.read(30)
            fn_len = int.from_bytes(lh[26:28], "little")
            ex_len = int.from_bytes(lh[28:30], "little")
            data_off = info.header_offset + 30 + fn_len + ex_len
            if data_off % 4 != 0:
                raise SystemExit(f"ERROR: resources.arsc offset {data_off} is not 4-byte aligned.")

if arm64_count == 0:
    raise SystemExit("ERROR: No arm64-v8a .so libraries found in APK.")

print(f"[PASS] Manifest exported rules verified and all {arm64_count} arm64-v8a .so libraries verified 16KB-aligned.")
PY

echo "=== ALL ANDROID 15 APK VALIDATION CHECKS PASSED ==="
