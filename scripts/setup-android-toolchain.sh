#!/usr/bin/env bash
# Install the JDK and Android SDK needed to build TowerScope AR, and point the
# Gradle build at them. No root or package manager required: everything lands
# in $TOOLCHAIN_DIR, and the JDK is fetched from Adoptium (Temurin).
#
# Usage:
#   scripts/setup-android-toolchain.sh            # install, idempotent
#   scripts/setup-android-toolchain.sh --check    # verify only, no downloads
#
# Overrides (environment variables):
#   TOOLCHAIN_DIR          default: $HOME/toolchain
#   JDK_VERSION            default: 17
#   ANDROID_PLATFORM       default: android-36
#   BUILD_TOOLS_VERSION    default: 36.0.0
#
# When it finishes, load the toolchain into your shell and build:
#   source "$TOOLCHAIN_DIR/env.sh"
#   ./gradlew :app:testDebugUnitTest
set -euo pipefail

TOOLCHAIN_DIR="${TOOLCHAIN_DIR:-$HOME/toolchain}"
JDK_VERSION="${JDK_VERSION:-17}"
ANDROID_PLATFORM="${ANDROID_PLATFORM:-android-36}"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-36.0.0}"

SDK_DIR="$TOOLCHAIN_DIR/android-sdk"
JDK_DIR="$TOOLCHAIN_DIR/jdk"
SDKMANAGER="$SDK_DIR/cmdline-tools/latest/bin/sdkmanager"

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

CHECK_ONLY=0
case "${1:-}" in
    --check) CHECK_ONLY=1 ;;
    "" ) ;;
    -h|--help) sed -n '2,20p' "$0"; exit 0 ;;
    *) echo "error: unknown argument '$1'" >&2; exit 2 ;;
esac

log()  { printf '\n==> %s\n' "$*"; }
fail() { printf 'error: %s\n' "$*" >&2; exit 1; }

jdk_installed()    { [ -x "$JDK_DIR/bin/java" ]; }
sdk_installed()    { [ -x "$SDKMANAGER" ] && [ -d "$SDK_DIR/platforms/$ANDROID_PLATFORM" ] && [ -d "$SDK_DIR/build-tools/$BUILD_TOOLS_VERSION" ]; }

# --- check mode ------------------------------------------------------------
if [ "$CHECK_ONLY" -eq 1 ]; then
    log "Checking toolchain in $TOOLCHAIN_DIR"
    status=0
    if jdk_installed; then
        echo "ok      JDK: $("$JDK_DIR/bin/java" -version 2>&1 | head -1)"
    else
        echo "MISSING JDK at $JDK_DIR"; status=1
    fi
    if [ -d "$SDK_DIR/platforms/$ANDROID_PLATFORM" ]; then
        echo "ok      platform: $ANDROID_PLATFORM"
    else
        echo "MISSING platform: $ANDROID_PLATFORM"; status=1
    fi
    if [ -d "$SDK_DIR/build-tools/$BUILD_TOOLS_VERSION" ]; then
        echo "ok      build-tools: $BUILD_TOOLS_VERSION"
    else
        echo "MISSING build-tools: $BUILD_TOOLS_VERSION"; status=1
    fi
    if [ -f "$REPO_ROOT/local.properties" ]; then
        echo "ok      local.properties: $(tr -d '\n' < "$REPO_ROOT/local.properties")"
    else
        echo "MISSING local.properties"; status=1
    fi
    if [ -f "$TOOLCHAIN_DIR/env.sh" ]; then
        echo "ok      env.sh: source $TOOLCHAIN_DIR/env.sh"
    else
        echo "MISSING $TOOLCHAIN_DIR/env.sh"; status=1
    fi
    exit "$status"
fi

# --- prerequisites ---------------------------------------------------------
for tool in curl tar unzip; do
    command -v "$tool" >/dev/null 2>&1 || fail "required tool not found: $tool"
done
[ -f "$REPO_ROOT/settings.gradle.kts" ] || fail "$REPO_ROOT does not look like the TowerScope repo"

mkdir -p "$TOOLCHAIN_DIR"

# --- JDK -------------------------------------------------------------------
if jdk_installed; then
    log "JDK already present: $("$JDK_DIR/bin/java" -version 2>&1 | head -1)"
else
    case "$(uname -m)" in
        x86_64|amd64)  ADOPTIUM_ARCH=x64 ;;
        aarch64|arm64) ADOPTIUM_ARCH=aarch64 ;;
        *) fail "unsupported CPU architecture: $(uname -m)" ;;
    esac
    JDK_URL="https://api.adoptium.net/v3/binary/latest/${JDK_VERSION}/ga/linux/${ADOPTIUM_ARCH}/jdk/hotspot/normal/eclipse"
    log "Downloading Temurin JDK ${JDK_VERSION} ($ADOPTIUM_ARCH)"
    TMP_DIR="$(mktemp -d)"
    trap 'rm -rf "$TMP_DIR"' EXIT
    curl -fsSL -o "$TMP_DIR/jdk.tar.gz" "$JDK_URL"
    tar -xzf "$TMP_DIR/jdk.tar.gz" -C "$TOOLCHAIN_DIR"
    EXTRACTED="$(find "$TOOLCHAIN_DIR" -maxdepth 1 -type d -name "jdk-${JDK_VERSION}*" | head -1)"
    [ -n "$EXTRACTED" ] || fail "JDK archive did not contain an expected jdk-${JDK_VERSION}* directory"
    ln -sfn "$EXTRACTED" "$JDK_DIR"
    rm -rf "$TMP_DIR"; trap - EXIT
    log "JDK installed: $("$JDK_DIR/bin/java" -version 2>&1 | head -1)"
fi

export JAVA_HOME="$JDK_DIR"
export PATH="$JAVA_HOME/bin:$PATH"

# --- Android SDK -----------------------------------------------------------
if sdk_installed; then
    log "Android SDK already present ($ANDROID_PLATFORM, build-tools $BUILD_TOOLS_VERSION)"
else
    if [ ! -x "$SDKMANAGER" ]; then
        log "Downloading Android command-line tools"
        TMP_CT="$(mktemp -d)"
        trap 'rm -rf "$TMP_CT"' EXIT
        curl -fsSL -o "$TMP_CT/repository2-3.xml" https://dl.google.com/android/repository/repository2-3.xml
        CT_ZIP="$(grep -o 'commandlinetools-linux-[0-9]*_latest\.zip' "$TMP_CT/repository2-3.xml" | sort -u | tail -1)"
        [ -n "$CT_ZIP" ] || fail "could not resolve the command-line tools package from Google's repository index"
        curl -fsSL -o "$TMP_CT/ct.zip" "https://dl.google.com/android/repository/$CT_ZIP"
        unzip -q "$TMP_CT/ct.zip" -d "$TMP_CT"
        mkdir -p "$SDK_DIR/cmdline-tools"
        rm -rf "$SDK_DIR/cmdline-tools/latest"
        mv "$TMP_CT/cmdline-tools" "$SDK_DIR/cmdline-tools/latest"
        rm -rf "$TMP_CT"; trap - EXIT
    fi

    log "Accepting SDK licenses"
    yes | "$SDKMANAGER" --sdk_root="$SDK_DIR" --licenses >/dev/null 2>&1 || true

    log "Installing platform-tools, platforms;$ANDROID_PLATFORM, build-tools;$BUILD_TOOLS_VERSION"
    "$SDKMANAGER" --sdk_root="$SDK_DIR" \
        "platform-tools" \
        "platforms;$ANDROID_PLATFORM" \
        "build-tools;$BUILD_TOOLS_VERSION" >/dev/null
fi

# --- wire it into the build ------------------------------------------------
printf 'sdk.dir=%s\n' "$SDK_DIR" > "$REPO_ROOT/local.properties"
log "Wrote $REPO_ROOT/local.properties (sdk.dir=$SDK_DIR)"

# A wrapper script cannot export into the caller's shell, so drop a file to source.
ENV_FILE="$TOOLCHAIN_DIR/env.sh"
cat > "$ENV_FILE" <<EOF
# Generated by scripts/setup-android-toolchain.sh. Source before building.
export JAVA_HOME="$JDK_DIR"
export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
export PATH="\$JAVA_HOME/bin:\$PATH"
EOF
log "Wrote $ENV_FILE"

cat <<EOF

Toolchain ready. Load it into this shell, then build:

  source "$ENV_FILE"
  ./gradlew :app:testDebugUnitTest

To make new shells pick it up automatically, add that source line to your
shell profile (for example ~/.bashrc).
EOF
