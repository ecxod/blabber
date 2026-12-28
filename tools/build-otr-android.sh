#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd "$(dirname "$0")/.." && pwd)"
go_binary="${BLABBER_GO_BIN:-go}"
sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
ndk_root="${ANDROID_NDK_HOME:-${sdk_root}/ndk/28.2.13676358}"
case "$(uname -s)" in
    Linux) ndk_host=linux-x86_64 ;;
    Darwin) ndk_host=darwin-x86_64 ;;
    *) echo 'Unsupported Android NDK build host.' >&2; exit 1 ;;
esac
compiler_root="$ndk_root/toolchains/llvm/prebuilt/$ndk_host/bin"
command -v "$go_binary" >/dev/null || { echo 'Go 1.27.5 is required to build the OTR bridge.' >&2; exit 1; }
test -x "$compiler_root/aarch64-linux-android23-clang" || { echo 'Android NDK 28.2.13676358 is required.' >&2; exit 1; }
cd "$project_root/Native/otr"
for abi in arm64-v8a armeabi-v7a; do
    case "$abi" in
        arm64-v8a) go_arch=arm64; compiler=aarch64-linux-android23-clang ;;
        armeabi-v7a) go_arch=arm; compiler=armv7a-linux-androideabi23-clang ;;
    esac
    output="$project_root/src/main/jniLibs/$abi"
    mkdir -p "$output"
    GOOS=android GOARCH="$go_arch" GOARM=7 CGO_ENABLED=1 CC="$compiler_root/$compiler" GOTOOLCHAIN=local \
        "$go_binary" build -mod=readonly -trimpath -buildvcs=false -buildmode=c-shared \
        -ldflags '-s -w -extldflags=-Wl,-z,max-page-size=16384' -o "$output/libblabber_otr.so" ./bridge
    rm -f "$output/libblabber_otr.h"
done
