#!/usr/bin/env bash
# Builds libomnidroid-eden.so (and the AdrenoTools hook libraries) inside the Docker builder.
#   docker build -t omnidroid-switch-builder modules/switch/engine
#   docker run --rm -v omnidroid-switch-build:/work -v "<repo>:/host-work" \
#       omnidroid-switch-builder bash /host-work/modules/switch/engine/build-linux.sh
# The /work volume keeps the Android SDK, a Linux copy of the Eden source with its CPM
# cache, and build trees. The workspace at /host-work only receives the staged libraries.
set -euo pipefail

CMDLINE_TOOLS=https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
export ANDROID_HOME=/work/sdk
export CCACHE_DIR=/work/ccache
HOST_SOURCE=/host-work/modules/switch/upstream/eden
SOURCE=/work/eden

NDK_VERSION=$(sed -n 's/.*ndkVersion *= *"\([^"]*\)".*/\1/p' "$HOST_SOURCE/src/android/app/build.gradle.kts" | head -1)
CMAKE_VERSION=$(grep -A2 'cmake {' "$HOST_SOURCE/src/android/app/build.gradle.kts" | sed -n 's/.*version *= *"\([^"]*\)".*/\1/p' | head -1)
CMAKE_VERSION=${CMAKE_VERSION:-3.31.6}

if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
    mkdir -p "$ANDROID_HOME/cmdline-tools"
    curl -fsSL "$CMDLINE_TOOLS" -o /tmp/cmdline-tools.zip
    unzip -q /tmp/cmdline-tools.zip -d "$ANDROID_HOME/cmdline-tools"
    mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
    rm /tmp/cmdline-tools.zip
fi
for package in "ndk;$NDK_VERSION" "cmake;$CMAKE_VERSION"; do
    directory="$ANDROID_HOME/${package/;//}"
    if [[ ! -d "$directory" ]]; then
        yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
        "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "$package"
    fi
done

# A Linux-native copy of the pinned commit (the Windows checkout has CRLF files).
COMMIT=$(git -c safe.directory='*' -C "$HOST_SOURCE" rev-parse HEAD)
if [[ ! -d "$SOURCE/.git" ]]; then
    git clone --no-checkout https://git.eden-emu.dev/eden-emu/eden.git "$SOURCE"
fi
git -C "$SOURCE" config core.autocrlf false
git -C "$SOURCE" fetch --quiet origin "$COMMIT" || git -C "$SOURCE" fetch --quiet origin
git -C "$SOURCE" checkout --quiet --detach "$COMMIT"

python3 /host-work/omnidroid-cores/build_eden.py --ref pinned --source "$SOURCE" \
    --build-root /work/omnidroid-switch-build --jobs "${SWITCH_BUILD_JOBS:-$(nproc)}" "$@"
