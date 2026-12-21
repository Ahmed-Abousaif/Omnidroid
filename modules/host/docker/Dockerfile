# One Linux builder for every Omnidroid engine (Eden, Vita3K, ARMSX3).
#   docker build -t omnidroid-engine-builder modules/host/docker
# Android SDK/NDK, sources, dependency caches and build trees live in the shared
# persistent /work volume (omnidroid-engine-build); see provision.sh.
FROM ubuntu:24.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential git ca-certificates curl zip unzip tar pkg-config ninja-build cmake \
    python3 ccache openjdk-17-jdk-headless glslang-tools autoconf automake libtool nasm yasm \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /work
