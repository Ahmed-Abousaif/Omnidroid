#!/usr/bin/env bash
# Builds libomnidroid-vita3k.so inside the Docker builder.
#   docker build -t omnidroid-vita-builder modules/vita/engine
#   docker run --rm -v omnidroid-vita-build:/work -v "<repo>:/host-work" \
#       omnidroid-vita-builder bash /host-work/modules/vita/engine/build-linux.sh
# The /work volume keeps the Android SDK, vcpkg, a Linux copy of the sources
# and build trees. The workspace at /host-work only receives the staged library.
set -euo pipefail

NDK_VERSION=29.0.14206865
CMDLINE_TOOLS=https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
export ANDROID_HOME=/work/sdk
export VCPKG_ROOT=/work/vcpkg
export CCACHE_DIR=/work/ccache

if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
    mkdir -p "$ANDROID_HOME/cmdline-tools"
    curl -fsSL "$CMDLINE_TOOLS" -o /tmp/cmdline-tools.zip
    unzip -q /tmp/cmdline-tools.zip -d "$ANDROID_HOME/cmdline-tools"
    mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
    rm /tmp/cmdline-tools.zip
fi
if [[ ! -d "$ANDROID_HOME/ndk/$NDK_VERSION" ]]; then
    yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
    "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "ndk;$NDK_VERSION"
fi

if [[ ! -x "$VCPKG_ROOT/vcpkg" ]]; then
    # Manifest baselines need the registry history, so keep a full clone.
    git clone https://github.com/microsoft/vcpkg.git "$VCPKG_ROOT"
    "$VCPKG_ROOT/bootstrap-vcpkg.sh" -disableMetrics
else
    git -C "$VCPKG_ROOT" fetch --quiet origin
fi

# Keep a Linux-native copy of the sources: the Windows checkout has CRLF files
# and no executable bits. Only the pinned commit and its submodules are copied.
SOURCE=/work/vita3k-plus
HOST_SOURCE=/host-work/modules/vita/upstream/vita3k-plus
COMMIT=$(git -c safe.directory='*' -C "$HOST_SOURCE" rev-parse HEAD)
if [[ ! -d "$SOURCE/.git" ]]; then
    git clone --no-checkout https://github.com/Ahmed-Abousaif/Vita3K-Plus.git "$SOURCE"
fi
git -C "$SOURCE" config core.autocrlf false
git -C "$SOURCE" fetch --quiet origin "$COMMIT" || git -C "$SOURCE" fetch --quiet origin
git -C "$SOURCE" checkout --quiet --detach "$COMMIT"
git -C "$SOURCE" submodule sync --quiet

python3 /host-work/omnidroid-cores/build_vita3k.py \
    --source "$SOURCE" --build-root /work/omnidroid-vita-build \
    --jobs "${VITA_BUILD_JOBS:-$(nproc)}" "$@"
