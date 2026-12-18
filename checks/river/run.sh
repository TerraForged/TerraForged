set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-river-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:libraries/Engine/build/classes/java/main:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
check_source=src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverCarver.java
if [ "${1:-}" = "--baseline" ]; then
    git show "${RIVER_BASELINE_REF:-f0efb1117643be6cd42a5c7d75a572df60157749}:$check_source" > "$check_dir/RiverCarver.java"
    check_source="$check_dir/RiverCarver.java"
fi
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -proc:none -cp "$check_cp" -d "$check_dir" "$check_source" checks/river/Check.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$check_cp" Check
