FROM ubuntu:24.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential git ca-certificates curl zip unzip tar pkg-config ninja-build cmake \
    python3 ccache openjdk-17-jdk-headless autoconf automake libtool nasm \
    && rm -rf /var/lib/apt/lists/*
# Android SDK/NDK, vcpkg and build trees live in the persistent /work volume.
WORKDIR /work
