#!/usr/bin/env bash
# Builds libomnidroid-eden.so (and the AdrenoTools hook libraries) in the shared engine
# builder; see modules/host/docker/provision.sh for the docker commands.
set -euo pipefail
source /host-work/modules/host/docker/provision.sh

HOST_SOURCE=/host-work/modules/switch/upstream/eden
GRADLE="$HOST_SOURCE/src/android/app/build.gradle.kts"
NDK_VERSION=$(sed -n 's/.*ndkVersion *= *"\([^"]*\)".*/\1/p' "$GRADLE" | head -1)
CMAKE_VERSION=$(grep -A2 'cmake {' "$GRADLE" | sed -n 's/.*version *= *"\([^"]*\)".*/\1/p' | head -1)
provision_sdk "ndk;$NDK_VERSION" "cmake;${CMAKE_VERSION:-3.31.6}"
provision_source https://git.eden-emu.dev/eden-emu/eden.git "$HOST_SOURCE" /work/eden

python3 /host-work/omnidroid-cores/build_eden.py --ref pinned --source /work/eden \
    --build-root /work/omnidroid-switch-build --jobs "${SWITCH_BUILD_JOBS:-$(nproc)}" "$@"
