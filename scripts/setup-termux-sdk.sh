#!/usr/bin/env bash
set -euo pipefail

# Sets up Android SDK Command-Line Tools (API 36) and Termux Gradle overrides.
# Run AFTER: pkg install -y openjdk-21 aapt2 apksigner d8 android-tools

SDK_ROOT="$HOME/android/sdk"
CMDL_ZIP_NAME="commandlinetools-linux-9862592_latest.zip"
CMDL_URL="https://dl.google.com/android/repository/${CMDL_ZIP_NAME}"
TMP_DIR="${TMPDIR:-$HOME/.cache/meemo-tmp}"

mkdir -p "$SDK_ROOT/cmdline-tools" "$TMP_DIR" "$HOME/.gradle"

if [ ! -x "$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager" ]; then
    echo "Downloading ${CMDL_ZIP_NAME}..."
    curl -fL --progress-bar "$CMDL_URL" -o "$TMP_DIR/$CMDL_ZIP_NAME"
    rm -rf "$TMP_DIR/cmdline-extract" "$SDK_ROOT/cmdline-tools/latest"
    mkdir -p "$TMP_DIR/cmdline-extract"
    unzip -q "$TMP_DIR/$CMDL_ZIP_NAME" -d "$TMP_DIR/cmdline-extract"
    mv "$TMP_DIR/cmdline-extract/cmdline-tools" "$SDK_ROOT/cmdline-tools/latest"
    rm -rf "$TMP_DIR/cmdline-extract" "$TMP_DIR/$CMDL_ZIP_NAME"
fi

export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export PATH="$SDK_ROOT/cmdline-tools/latest/bin:$PATH"

echo "Accepting Android SDK licenses..."
yes | sdkmanager --licenses >/dev/null || true

echo "Installing platforms;android-36 and build-tools;36.0.0..."
sdkmanager "platforms;android-36" "build-tools;36.0.0"

AAPT2_BIN="$(command -v aapt2)"
cat > "$HOME/.gradle/gradle.properties" <<EOF
android.aapt2FromMavenOverride=${AAPT2_BIN}
org.gradle.jvmargs=-Xmx1536m -XX:+UseG1GC -Dfile.encoding=UTF-8
org.gradle.workers.max=2
EOF

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cat > "$PROJECT_DIR/local.properties" <<EOF
sdk.dir=${SDK_ROOT}
EOF

echo "=== Android SDK Setup Complete ==="
echo "SDK_ROOT=${SDK_ROOT}"
echo "AAPT2_OVERRIDE=${AAPT2_BIN}"
ls -la "$SDK_ROOT/platforms" "$SDK_ROOT/build-tools"
