set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-watershed-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:libraries/Engine/build/classes/java/main:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -proc:none -cp "$check_cp" -d "$check_dir" src/main/java/com/terraforged/mod/worldgen/noise/continent/WatershedContinentNoise.java src/main/java/com/terraforged/mod/worldgen/noise/continent/watershed/Watershed.java src/main/java/com/terraforged/mod/worldgen/noise/continent/watershed/WatershedPlanner.java src/main/java/com/terraforged/mod/worldgen/noise/continent/river/WatershedCache.java checks/watershed/Check.java checks/watershed/Atlas.java checks/watershed/SamplerCheck.java
if [ "${1:-}" = "--world" ]; then
    "${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx2G -Djava.awt.headless=true -cp "$check_dir:$check_cp" Atlas --world "${2:-build/watershed-world.png}"
    exit 0
fi
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$check_cp" Check
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$check_cp" SamplerCheck

if [ "${1:-}" = "--atlas" ]; then
    "${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx2G -Djava.awt.headless=true -cp "$check_dir:$check_cp" Atlas "${2:-build/watershed-atlas}"
fi
