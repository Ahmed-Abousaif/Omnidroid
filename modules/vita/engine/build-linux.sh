#!/usr/bin/env bash
# Builds libomnidroid-vita3k.so in the shared engine builder; see
# modules/host/docker/provision.sh for the docker commands.
set -euo pipefail
source /host-work/modules/host/docker/provision.sh

provision_sdk "ndk;29.0.14206865"
export VCPKG_ROOT=/work/vcpkg
if [[ ! -x "$VCPKG_ROOT/vcpkg" ]]; then
    # Manifest baselines need the registry history, so keep a full clone.
    git clone https://github.com/microsoft/vcpkg.git "$VCPKG_ROOT"
    "$VCPKG_ROOT/bootstrap-vcpkg.sh" -disableMetrics
else
    git -C "$VCPKG_ROOT" fetch --quiet origin
fi
provision_source https://github.com/Ahmed-Abousaif/Vita3K-Plus.git \
    /host-work/modules/vita/upstream/vita3k-plus /work/vita3k-plus

python3 /host-work/omnidroid-cores/build_vita3k.py \
    --source /work/vita3k-plus --build-root /work/omnidroid-vita-build \
    --jobs "${VITA_BUILD_JOBS:-$(nproc)}" "$@"
