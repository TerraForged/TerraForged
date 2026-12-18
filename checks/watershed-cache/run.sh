set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-watershed-cache-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -proc:none -cp "$check_cp" -d "$check_dir" src/main/java/com/terraforged/mod/util/storage/TwoGenerationCache.java src/main/java/com/terraforged/mod/worldgen/noise/continent/river/WatershedCache.java checks/watershed-cache/Check.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$check_cp" Check
