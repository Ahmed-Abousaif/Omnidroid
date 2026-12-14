FROM ubuntu:24.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential git ca-certificates curl zip unzip tar pkg-config ninja-build \
    python3 ccache openjdk-17-jdk-headless glslang-tools autoconf automake libtool nasm \
    && rm -rf /var/lib/apt/lists/*
# Android SDK/NDK, Eden's CPM cache and build trees live in the persistent /work volume.
WORKDIR /work
