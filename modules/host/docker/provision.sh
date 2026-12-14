# Shared setup for the engine builds, sourced by modules/<console>/engine/build-linux.sh.
# All engines use one /work volume: the Android SDK (each NDK and CMake once), the
# shared ccache, and per-engine source copies and build trees side by side.
#   docker run --rm -v omnidroid-engine-build:/work -v "<repo>:/host-work" \
#       omnidroid-engine-builder bash /host-work/modules/<console>/engine/build-linux.sh

CMDLINE_TOOLS=https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
export ANDROID_HOME=/work/sdk
export CCACHE_DIR=/work/ccache

# provision_sdk "ndk;<version>" "cmake;<version>" ...
provision_sdk() {
    if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
        mkdir -p "$ANDROID_HOME/cmdline-tools"
        curl -fsSL "$CMDLINE_TOOLS" -o /tmp/cmdline-tools.zip
        unzip -q /tmp/cmdline-tools.zip -d "$ANDROID_HOME/cmdline-tools"
        mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
        rm /tmp/cmdline-tools.zip
    fi
    local package
    for package in "$@"; do
        if [[ ! -d "$ANDROID_HOME/${package/;//}" ]]; then
            yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
            "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "$package"
        fi
    done
}

# provision_source <remote> <host checkout> <volume copy>
# A Linux-native copy of the host checkout's pinned commit: the Windows checkout
# has CRLF files and no executable bits.
provision_source() {
    local remote=$1 host=$2 copy=$3 commit
    commit=$(git -c safe.directory='*' -C "$host" rev-parse HEAD)
    if [[ ! -d "$copy/.git" ]]; then
        git clone --no-checkout "$remote" "$copy"
    fi
    git -C "$copy" config core.autocrlf false
    git -C "$copy" fetch --quiet origin "$commit" || git -C "$copy" fetch --quiet origin
    git -C "$copy" checkout --quiet --detach "$commit"
    git -C "$copy" submodule sync --quiet
}
