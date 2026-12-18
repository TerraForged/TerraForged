set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-continental-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:libraries/Engine/build/classes/java/main:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -proc:none -cp "$check_cp" -d "$check_dir" src/main/java/com/terraforged/mod/worldgen/noise/ContinentMode.java src/main/java/com/terraforged/mod/worldgen/noise/NoiseGenerator.java src/main/java/com/terraforged/mod/worldgen/noise/continent/ContinentalNoise.java src/main/java/com/terraforged/mod/util/storage/TwoGenerationCache.java src/main/java/com/terraforged/mod/worldgen/noise/continent/river/WatershedCache.java src/main/java/com/terraforged/mod/worldgen/noise/continent/continental/*.java checks/continental/*.java
mode="${1:---check}"
case "$mode" in
--check) main=Check ;;
--metrics) main=CoarseMetrics ;;
--sampler) main=SamplerCheck ;;
--benchmark) main=Benchmark ;;
--reach) main=Reach ;;
--hydrology) main=Hydrology ;;
--precision) main=FieldPrecision ;;
--plan-benchmark) main=PlanBenchmark ;;
--wetlands) main=Wetlands ;;
--chunk-benchmark) main=ChunkBenchmark ;;
--crossings) main=Crossings ;;
--geometry) main=Geometry ;;
--transitions) main=Transitions ;;
--targets) main=Targets ;;
--atlas) main=Atlas ;;
*) exit 2 ;;
esac
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx2G -Djava.awt.headless=true -Datlas.size="${ATLAS_SIZE:-768}" -cp "$check_dir:$check_cp" "$main" "${@:2}"
