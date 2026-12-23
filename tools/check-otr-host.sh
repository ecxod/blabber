#!/usr/bin/env bash
set -euo pipefail
project_root="$(cd "$(dirname "$0")/.." && pwd)"
go_binary="${BLABBER_GO_BIN:-go}"
java_root="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"
output="$project_root/build/otr-host"
mkdir -p "$output/classes"
cd "$project_root/Native/otr"
GOTOOLCHAIN=local "$go_binary" test -count=1 ./internal/otr
GOOS=linux GOARCH=amd64 CGO_ENABLED=1 CC=gcc CGO_CFLAGS="-I$java_root/include -I$java_root/include/linux" GOTOOLCHAIN=local \
    "$go_binary" build -mod=readonly -trimpath -buildvcs=false -buildmode=c-shared -o "$output/libblabber_otr.so" ./bridge
"$java_root/bin/javac" -d "$output/classes" "$project_root/src/main/java/eu/siacs/conversations/crypto/otr/NativeOtr.java" "$project_root/tools/OtrNativeSmoke.java"
"$java_root/bin/java" -Djava.library.path="$output" -cp "$output/classes" OtrNativeSmoke
