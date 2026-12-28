#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd "$(dirname "$0")/.." && pwd)"
go_binary="${BLABBER_GO_BIN:-go}"
case "$(uname -s)" in
    Linux)
        host_os=linux; jni_platform=linux; library_name=libblabber_otr.so
        java_root="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"
        host_cc="${CC:-gcc}"
        ;;
    Darwin)
        host_os=darwin; jni_platform=darwin; library_name=libblabber_otr.dylib
        java_root="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
        host_cc="${CC:-clang}"
        ;;
    *) echo 'Unsupported JNI test host.' >&2; exit 1 ;;
esac
host_arch="$("$go_binary" env GOHOSTARCH)"
output="$project_root/build/otr-host"
mkdir -p "$output/classes"
cd "$project_root/Native/otr"
GOTOOLCHAIN=local "$go_binary" test -count=1 ./internal/otr
GOOS="$host_os" GOARCH="$host_arch" CGO_ENABLED=1 CC="$host_cc" CGO_CFLAGS="-I$java_root/include -I$java_root/include/$jni_platform" GOTOOLCHAIN=local \
    "$go_binary" build -mod=readonly -trimpath -buildvcs=false -buildmode=c-shared -o "$output/$library_name" ./bridge
"$java_root/bin/javac" -d "$output/classes" "$project_root/src/main/java/de/xmpp/blabber/crypto/otr/NativeOtr.java" "$project_root/tools/OtrNativeSmoke.java"
"$java_root/bin/java" -Djava.library.path="$output" -cp "$output/classes" OtrNativeSmoke
