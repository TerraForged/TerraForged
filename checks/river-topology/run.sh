set -eu
cd "$(dirname "$0")/../.."
: "${JAVA_HOME:?Set JAVA_HOME to JDK 21}"
RIVER_CLASSPATH="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:libraries/Engine/build/classes/java/main:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
check_dir="$(mktemp -d "$PWD/build-river-topology.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
if [ "${1:-}" = "--baseline" ]; then
    git show "${RIVER_BASELINE_REF:-9fa22168f0c675a5e55c17f8ba11613b7be7499b}:src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverGenerator.java" > ${check_dir}/RiverGenerator.java
    "$JAVA_HOME/bin/javac" -proc:none -cp "$RIVER_CLASSPATH" -d ${check_dir} ${check_dir}/RiverGenerator.java
fi
"$JAVA_HOME/bin/javac" -proc:none -cp "$RIVER_CLASSPATH" -d ${check_dir} checks/river-topology/RiverOrderCheck.java
"$JAVA_HOME/bin/java" -cp "${check_dir}:$RIVER_CLASSPATH" RiverOrderCheck "$@"
