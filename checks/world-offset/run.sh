set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-offset-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:libraries/Engine/build/classes/java/main:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
check_source=src/main/java/com/terraforged/mod/worldgen/noise/continent/ContinentGenerator.java
if [ "${1:-}" = "--baseline" ]; then
    git show "${OFFSET_BASELINE_REF:-9fa22168f0c675a5e55c17f8ba11613b7be7499b}:$check_source" > "$check_dir/ContinentGenerator.java"
    check_source="$check_dir/ContinentGenerator.java"
fi
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -proc:none -cp "$check_cp" -d "$check_dir" "$check_source" checks/world-offset/Check.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$check_cp" Check
