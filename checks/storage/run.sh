set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-storage-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
javac_bin="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
"$javac_bin" -d "$check_dir" checks/storage/stubs/com/terraforged/mod/Environment.java checks/storage/stubs/com/terraforged/noise/util/NoiseUtil.java checks/storage/stubs/net/minecraft/util/Mth.java checks/storage/stubs/it/unimi/dsi/fastutil/HashCommon.java src/main/java/com/terraforged/mod/util/storage/{ObjectPool,LongCache,LossyCache,LockUtil}.java checks/storage/Check.java
"$java_bin" -cp "$check_dir" Check
