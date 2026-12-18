set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-reentry-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:NeoForge/build/resources/main:libraries/Engine/build/classes/java/main:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
check_sources="checks/terrain-reentry/stubs/net/minecraft/world/level/dimension/DimensionType.java checks/terrain-reentry/Check.java"
if [ "${1:-}" = "--baseline" ]; then
    shift
    erosion=src/main/java/com/terraforged/mod/worldgen/noise/erosion
    mkdir "$check_dir/baseline"
    for name in ErodedNoiseGenerator NoiseResource; do
        git show "${REENTRY_BASELINE_REF:-9692e480f706619cec3ceee25338d1c89f076869}:$erosion/$name.java" > "$check_dir/baseline/$name.java"
    done
    check_sources="$check_sources $check_dir/baseline/ErodedNoiseGenerator.java $check_dir/baseline/NoiseResource.java"
fi
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" --release 21 -proc:none -cp "$check_cp" -d "$check_dir" $check_sources
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -XX:ActiveProcessorCount="${REENTRY_PROCESSORS:-24}" -cp "$check_dir:$check_cp" Check "$@"
