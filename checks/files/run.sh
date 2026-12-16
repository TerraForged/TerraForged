#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
output="$root/build/manual-checks/files"
mkdir -p "$output"
case_dir="$(mktemp -d "$output/case.XXXXXX")"
trap 'rm -rf "$case_dir"' EXIT
jdk_bin="${JAVA_HOME:+$JAVA_HOME/bin/}"
"${jdk_bin}javac" --release 17 -d "$case_dir/classes" "$root/src/main/java/com/terraforged/mod/util/FileUtil.java" "$root/checks/files/Check.java"
"${jdk_bin}java" -cp "$case_dir/classes" Check "$case_dir"
