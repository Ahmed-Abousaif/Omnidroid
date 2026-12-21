#!/usr/bin/env bash
# Builds libomnidroid-armsx3.so in the shared engine builder; see
# modules/host/docker/provision.sh for the docker commands.
set -euo pipefail
source /host-work/modules/host/docker/provision.sh

# Keep in step with NDK_VERSION and CMAKE_VERSION in omnidroid-cores/build_armsx3.py.
provision_sdk "ndk;29.0.14206865" "cmake;3.30.5"
provision_source https://github.com/ARMSX2/ARMSX3.git /host-work/modules/ps3/upstream/armsx3 /work/armsx3

python3 /host-work/omnidroid-cores/build_armsx3.py \
    --source /work/armsx3 --build-root /work/omnidroid-ps3-build \
    --jobs "${PS3_BUILD_JOBS:-2}" "$@"
