#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BUNDLE_PATH=""
DESKTOP_JAR="${MORPHE_DESKTOP_JAR:-$ROOT_DIR/build/tools/morphe-desktop-2.9.0-all.jar}"
OFFICIAL_BUNDLE="${OFFICIAL_BUNDLE:-$ROOT_DIR/build/tools/patches-2.8.0.mpp}"
ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"

KEYSTORE_DIR="${XDG_DATA_HOME:-$HOME/.local/share}/morphe-dev"
KEYSTORE_PATH="${MORPHE_DEV_KEYSTORE:-$KEYSTORE_DIR/dev-youtube.keystore}"
KEYSTORE_ALIAS="${MORPHE_DEV_KEY_ALIAS:-MorpheDev}"
KEYSTORE_PASS="${MORPHE_DEV_KEY_PASS:-morphe-dev-pass}"

TARGET_YOUTUBE_VERSION="21.35.448"
EXP_PACKAGE_NAME=""
STANDALONE_DEFAULT_PACKAGE="org.diogoandrade.youtube"
INTEGRATED_DEFAULT_PACKAGE="app.morphe.org.diogoandrade.youtube"
PROTECTED_PACKAGES=("com.google.android.youtube" "app.morphe.android.youtube")

OUT_APK="${TMPDIR:-/tmp}/morphe-youtube-exp/youtube-category-colors-exp.apk"
APK_PATH="${YOUTUBE_APK:-}"
UNSELECTED_COLOR="#F4DB75"
SELECTED_COLOR="#183B6A"

MODE="integrated" # integrated | standalone
ALL_OFFICIAL=0
DO_INSTALL=0
SKIP_BUILD=0
SKIP_TESTS=0
RUN_ART_PROBE="auto" # auto | always | never
DEVICE_SERIAL=""

log_step() { printf '\n==> %s\n' "$1"; }
log_ok()   { printf '[OK] %s\n' "$1"; }
log_warn() { printf '[WARN] %s\n' "$1" >&2; }
log_err()  { printf '[ERROR] %s\n' "$1" >&2; }

usage() {
    cat <<'EOF'
Usage: ./test.sh [options] [youtube-21.35.448.apk]

Builds, tests, verifies the Morphe patch bundle, optionally patches a local
YouTube APK using Morphe Desktop into an isolated experimental package, and
optionally installs it over ADB after explicit confirmation.

Options:
  --apk <path>               Local original YouTube APK (target: 21.35.448)
  -o, --out <path>           Output experimental APK path
                             (default: /tmp/morphe-youtube-exp/youtube-category-colors-exp.apk)
  --package-name <pkg>       Distinct package ID for the experimental APK
                             (default: org.diogoandrade.youtube in --standalone,
                              app.morphe.org.diogoandrade.youtube in integrated mode)
  --unselected-color <hex>   #RRGGBB or empty (default: #F4DB75)
  --selected-color <hex>     #RRGGBB or empty (default: #183B6A)
  --standalone               Patch exclusively with Diogo's Patches (Isolate package +
                             Custom category colors; no official bundle)
  --all-official             Include all default official patches alongside Clone app
                             and Custom category colors (default uses minimal official set)
  --install                  Prompt for confirmation and install experimental APK via ADB
  --serial <serial>          ADB device serial (optional)
  --art-probe                Require ART dalvikvm bundle discovery test on device
  --no-art-probe             Skip ART dalvikvm probe even if a device is connected
  --skip-build               Skip ./gradlew buildAndroid
  --skip-tests               Skip unit tests
  -h, --help                 Show this help
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --apk)
            [[ $# -ge 2 ]] || { log_err "--apk requires a path"; exit 2; }
            APK_PATH="$2"; shift 2 ;;
        -o|--out)
            [[ $# -ge 2 ]] || { log_err "$1 requires a path"; exit 2; }
            OUT_APK="$2"; shift 2 ;;
        --package-name)
            [[ $# -ge 2 ]] || { log_err "--package-name requires a package ID"; exit 2; }
            EXP_PACKAGE_NAME="$2"; shift 2 ;;
        --unselected-color)
            [[ $# -ge 2 ]] || { log_err "--unselected-color requires a value"; exit 2; }
            UNSELECTED_COLOR="$2"; shift 2 ;;
        --selected-color)
            [[ $# -ge 2 ]] || { log_err "--selected-color requires a value"; exit 2; }
            SELECTED_COLOR="$2"; shift 2 ;;
        --standalone)
            MODE="standalone"; shift ;;
        --all-official)
            ALL_OFFICIAL=1; shift ;;
        --install)
            DO_INSTALL=1; shift ;;
        --serial)
            [[ $# -ge 2 ]] || { log_err "--serial requires a value"; exit 2; }
            DEVICE_SERIAL="$2"; shift 2 ;;
        --art-probe)
            RUN_ART_PROBE="always"; shift ;;
        --no-art-probe)
            RUN_ART_PROBE="never"; shift ;;
        --skip-build)
            SKIP_BUILD=1; shift ;;
        --skip-tests)
            SKIP_TESTS=1; shift ;;
        -h|--help)
            usage; exit 0 ;;
        -*)
            log_err "Unknown option: $1"; usage; exit 2 ;;
        *)
            if [[ -z "$APK_PATH" ]]; then
                APK_PATH="$1"; shift
            else
                log_err "Unexpected argument: $1"; usage; exit 2
            fi ;;
    esac
done

is_protected_package() {
    local pkg="$1"
    for protected in "${PROTECTED_PACKAGES[@]}"; do
        if [[ "$pkg" == "$protected" ]]; then
            return 0
        fi
    done
    return 1
}

find_sdk_tool() {
    local tool="$1"
    if command -v "$tool" >/dev/null 2>&1; then
        command -v "$tool"
        return 0
    fi
    if [[ -d "$ANDROID_SDK/build-tools" ]]; then
        local found
        found="$(find "$ANDROID_SDK/build-tools" -maxdepth 2 -type f -name "$tool" | sort -V | tail -n 1 || true)"
        if [[ -n "$found" && -x "$found" ]]; then
            printf '%s\n' "$found"
            return 0
        fi
    fi
    return 1
}

read_apk_field() {
    local apk="$1"
    local field="$2"
    local aapt2_bin
    if aapt2_bin="$(find_sdk_tool aapt2)"; then
        local badging
        badging="$("$aapt2_bin" dump badging "$apk" 2>/dev/null | head -n 1 || true)"
        if [[ "$badging" =~ $field=\'([^\']+)\' ]]; then
            printf '%s\n' "${BASH_REMATCH[1]}"
            return 0
        fi
    fi
    return 1
}

adb_cmd() {
    if [[ -n "$DEVICE_SERIAL" ]]; then
        adb -s "$DEVICE_SERIAL" "$@"
    else
        adb "$@"
    fi
}

has_adb_device() {
    command -v adb >/dev/null 2>&1 || return 1
    if [[ -n "$DEVICE_SERIAL" ]]; then
        adb devices | awk 'NR>1 && $2=="device" {print $1}' | grep -Fxq "$DEVICE_SERIAL"
    else
        adb devices | awk 'NR>1 && $2=="device" {found=1} END {exit !found}'
    fi
}

# 1. Check prerequisites
log_step "1. Checking prerequisites"
for cmd in java unzip keytool python3; do
    if ! command -v "$cmd" >/dev/null 2>&1; then
        log_err "Missing required command: $cmd"
        exit 1
    fi
done
[[ -x "$ROOT_DIR/gradlew" ]] || { log_err "Gradle wrapper not found at $ROOT_DIR/gradlew"; exit 1; }
[[ -f "$DESKTOP_JAR" ]] || { log_err "Morphe Desktop JAR not found at $DESKTOP_JAR"; exit 1; }
[[ -d "$ANDROID_SDK/platforms" ]] || { log_err "Android SDK platforms not found in $ANDROID_SDK"; exit 1; }

if [[ "$MODE" == "integrated" && ! -f "$OFFICIAL_BUNDLE" ]]; then
    log_err "Official Morphe bundle not found at $OFFICIAL_BUNDLE (use --standalone or set OFFICIAL_BUNDLE)"
    exit 1
fi

if [[ -z "$EXP_PACKAGE_NAME" ]]; then
    if [[ "$MODE" == "standalone" ]]; then
        EXP_PACKAGE_NAME="$STANDALONE_DEFAULT_PACKAGE"
    else
        EXP_PACKAGE_NAME="$INTEGRATED_DEFAULT_PACKAGE"
    fi
fi

if is_protected_package "$EXP_PACKAGE_NAME"; then
    log_err "Refusing protected package name '$EXP_PACKAGE_NAME' (must not overwrite stock or existing Morphe YouTube)"
    exit 1
fi
if [[ "$MODE" == "integrated" && "$EXP_PACKAGE_NAME" != app.morphe.* ]]; then
    log_warn "MicroG support prefixes non-original package names with 'app.morphe.'; consider app.morphe.org.diogoandrade.youtube"
fi

log_ok "Java: $(java -version 2>&1 | head -n 1)"
log_ok "Morphe Desktop: $DESKTOP_JAR"
log_ok "Android SDK: $ANDROID_SDK"

# 2. Build Android patch bundle
if [[ "$SKIP_BUILD" -eq 0 ]]; then
    log_step "2. Building Android patch bundle (./gradlew buildAndroid)"
    (cd "$ROOT_DIR" && ./gradlew buildAndroid --console=plain)
else
    log_step "2. Skipping build (--skip-build)"
fi
BUNDLE_PATH="$(find "$ROOT_DIR/patches/build/libs" -maxdepth 1 -type f -name "patches-*.mpp" | sort -V | tail -n 1 || true)"
[[ -n "$BUNDLE_PATH" && -f "$BUNDLE_PATH" ]] || { log_err "Bundle not found in $ROOT_DIR/patches/build/libs"; exit 1; }
log_ok "Bundle: $BUNDLE_PATH"

# 3. Run automated unit tests
if [[ "$SKIP_TESTS" -eq 0 ]]; then
    log_step "3. Running automated unit tests"
    (cd "$ROOT_DIR" && ./gradlew :patches:test :extensions:youtube:testDebugUnitTest --console=plain)
    log_ok "All unit tests passed"
else
    log_step "3. Skipping unit tests (--skip-tests)"
fi

# 4. Verify generated bundle structure and discovery
log_step "4. Verifying generated bundle"
unzip -tq "$BUNDLE_PATH" >/dev/null
python3 - "$BUNDLE_PATH" <<'PY'
import sys, zipfile
path = sys.argv[1]
with zipfile.ZipFile(path) as z:
    manifest = z.read("META-INF/MANIFEST.MF").decode("utf-8", "replace")
    assert "Name: Diogo's Patches" in manifest, f"Unexpected bundle Name in manifest:\n{manifest}"
    names = set(z.namelist())
    for required in ("classes.dex", "META-INF/morphe/patch-classes", "extensions/youtube.mpe"):
        assert required in names, f"Missing {required} in {path}"
        assert z.getinfo(required).file_size > 0, f"Empty {required} in {path}"
print("Archive manifest, classes.dex, patch-classes, and extensions/youtube.mpe verified.")
PY

LIST_OUTPUT="$(java -jar "$DESKTOP_JAR" list-patches --patches="$BUNDLE_PATH" -p -v -o -x)"
if ! grep -q "Name: Custom category colors" <<<"$LIST_OUTPUT"; then
    log_err "Morphe Desktop did not discover 'Custom category colors' in $BUNDLE_PATH"
    exit 1
fi
log_ok "Morphe Desktop discovered 'Custom category colors' in $BUNDLE_PATH"

if [[ "$RUN_ART_PROBE" == "always" ]] || { [[ "$RUN_ART_PROBE" == "auto" ]] && has_adb_device; }; then
    log_step "4b. Running ART dalvikvm bundle discovery check on connected device"
    has_adb_device || { log_err "--art-probe requested but no ADB device is connected"; exit 1; }
    (cd "$ROOT_DIR" && ./gradlew :patches:prepareAndroidProbe --console=plain)
    REMOTE_DIR="/data/local/tmp/morphe-probe-$$"
    cleanup_probe() {
        adb_cmd shell "rm -rf '$REMOTE_DIR'" >/dev/null 2>&1 || true
    }
    trap cleanup_probe EXIT
    adb_cmd shell "mkdir -p '$REMOTE_DIR'"
    adb_cmd push "$ROOT_DIR/patches/build/probe/host.jar" "$REMOTE_DIR/host.jar" >/dev/null
    adb_cmd push "$BUNDLE_PATH" "$REMOTE_DIR/bundle.mpp" >/dev/null
    ART_OUT="$(adb_cmd shell "dalvikvm -cp '$REMOTE_DIR/host.jar' app.template.patches.AndroidDiscovery '$REMOTE_DIR/bundle.mpp'")"
    cleanup_probe
    trap - EXIT
    printf '%s\n' "$ART_OUT"
    grep -q "Custom category colors" <<<"$ART_OUT" || { log_err "ART probe failed"; exit 1; }
    log_ok "Android ART discovery verified"
fi

# 5. Patch local YouTube APK if provided
if [[ -z "$APK_PATH" ]]; then
    log_step "5. Original YouTube APK not provided"
    log_warn "No local original YouTube APK ($TARGET_YOUTUBE_VERSION) was provided."
    printf 'To patch and test on YouTube, supply a local original APK (not downloaded automatically):\n'
    printf '  ./test.sh --apk /path/to/youtube-%s.apk\n' "$TARGET_YOUTUBE_VERSION"
    printf 'Optional install after patching (prompts for confirmation, uses %s):\n' "$EXP_PACKAGE_NAME"
    printf '  ./test.sh --apk /path/to/youtube-%s.apk --install\n' "$TARGET_YOUTUBE_VERSION"
    exit 0
fi

[[ -f "$APK_PATH" ]] || { log_err "YouTube APK not found: $APK_PATH"; exit 1; }

log_step "5. Inspecting input APK and preparing dev keystore"
INPUT_PKG="$(read_apk_field "$APK_PATH" "name" || true)"
INPUT_VER="$(read_apk_field "$APK_PATH" "versionName" || true)"
if [[ -n "$INPUT_PKG" ]]; then
    log_ok "Input APK package: $INPUT_PKG (version: ${INPUT_VER:-unknown})"
    if [[ "$INPUT_PKG" != "com.google.android.youtube" ]]; then
        log_err "Expected com.google.android.youtube APK, got '$INPUT_PKG'"
        exit 1
    fi
fi
if [[ -n "$INPUT_VER" && "$INPUT_VER" != "$TARGET_YOUTUBE_VERSION" ]]; then
    log_warn "Input APK version is '$INPUT_VER', whereas target is '$TARGET_YOUTUBE_VERSION'."
fi

mkdir -p "$KEYSTORE_DIR" "$(dirname "$OUT_APK")"
if [[ ! -f "$KEYSTORE_PATH" ]]; then
    keytool -genkeypair -v \
        -keystore "$KEYSTORE_PATH" \
        -storetype PKCS12 \
        -storepass "$KEYSTORE_PASS" \
        -keypass "$KEYSTORE_PASS" \
        -alias "$KEYSTORE_ALIAS" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Morphe Dev, OU=Dev, O=MorpheDev, L=Local, ST=Local, C=FR" >/dev/null
    log_ok "Created stable dev keystore: $KEYSTORE_PATH"
else
    log_ok "Using existing dev keystore: $KEYSTORE_PATH"
fi

log_step "6. Patching YouTube APK with Morphe Desktop"
PATCH_ARGS=(
    patch
    --validate
    --verify-with-sdk "$ANDROID_SDK"
    --keystore "$KEYSTORE_PATH"
    --keystore-entry-alias "$KEYSTORE_ALIAS"
    --keystore-password "$KEYSTORE_PASS"
    --keystore-entry-password "$KEYSTORE_PASS"
    --signer "MorpheDev"
    -o "$OUT_APK"
)

if [[ "$MODE" == "standalone" ]]; then
    PATCH_ARGS+=(
        --exclusive
        -p "$BUNDLE_PATH"
        -e "Isolate package"
        "-OpackageName=$EXP_PACKAGE_NAME"
        -e "Custom category colors"
        "-OunselectedColor=$UNSELECTED_COLOR"
        "-OselectedColor=$SELECTED_COLOR"
    )
else
    if [[ "$ALL_OFFICIAL" -eq 0 ]]; then
        PATCH_ARGS+=(--exclusive)
    fi
    PATCH_ARGS+=(
        -p "$BUNDLE_PATH"
        -e "Custom category colors"
        "-OunselectedColor=$UNSELECTED_COLOR"
        "-OselectedColor=$SELECTED_COLOR"
        -p "$OFFICIAL_BUNDLE"
        -e "MicroG support"
        -e "Clone app"
        "-OpackageName=$EXP_PACKAGE_NAME"
        -e "Hide layout components"
    )
fi

PATCH_ARGS+=("$APK_PATH")

rm -f "$OUT_APK"
java -jar "$DESKTOP_JAR" "${PATCH_ARGS[@]}"
[[ -f "$OUT_APK" ]] || { log_err "Patched APK was not created at $OUT_APK"; exit 1; }

OUT_PKG="$(read_apk_field "$OUT_APK" "name" || true)"
OUT_VER="$(read_apk_field "$OUT_APK" "versionName" || true)"
if apksigner_bin="$(find_sdk_tool apksigner)"; then
    "$apksigner_bin" verify --print-certs "$OUT_APK" >/dev/null
    log_ok "APK signature verified with apksigner"
fi
log_ok "Generated experimental APK: $OUT_APK (package: ${OUT_PKG:-unknown}, version: ${OUT_VER:-unknown})"

# 7. Optional ADB install with strict safety checks
if [[ "$DO_INSTALL" -eq 1 ]]; then
    log_step "7. Installing experimental APK via ADB"
    has_adb_device || { log_err "No ADB device connected"; exit 1; }

    [[ -n "$OUT_PKG" ]] || { log_err "Could not verify output APK package name via aapt2; refusing install"; exit 1; }
    if is_protected_package "$OUT_PKG"; then
        log_err "Refusing to install protected package '$OUT_PKG'"
        exit 1
    fi

    printf 'Target experimental package: %s\n' "$OUT_PKG"
    printf 'Existing installations (com.google.android.youtube, app.morphe.android.youtube) will NOT be touched.\n'
    read -r -p "Install $OUT_APK ($OUT_PKG) via ADB? [y/N] " REPLY
    if [[ ! "$REPLY" =~ ^[Yy]$ ]]; then
        log_warn "Installation cancelled by user."
        exit 0
    fi

    adb_cmd install -r "$OUT_APK"
    log_ok "Experimental APK installed as $OUT_PKG"
else
    log_step "7. ADB installation skipped (pass --install to install after confirmation)"
fi
