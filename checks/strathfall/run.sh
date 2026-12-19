set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-strathfall-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
check_cp="NeoForge/build/moddev/artifacts/neoforge-21.1.268.jar:NeoForge/build/classes/java/main:libraries/Engine/build/classes/java/main:libraries/Engine/src/main/resources:src/main/resources:libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main:$(paste -sd: NeoForge/build/moddev/dataLegacyClasspath.txt)"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -nowarn -proc:none -cp "$check_cp" -d "$check_dir" checks/strathfall/*.java
mode="${1:---atlas}"
case "$mode" in
--atlas) main=AtlasRender ;;
--blocks) main=BlockRender ;;
--erosion) main=ErosionRender ;;
--probe) main=Probe ;;
--find-falls) main=FindFalls ;;
--preview) main=PreviewRender ;;
--find-forms) main=FindForms ;;
--find-hills) main=FindHills ;;
--find-ice) main=FindIce ;;
--find-jungle) main=FindJungle ;;
--find-sandstone) main=FindSandstone ;;
--hill-profile) main=HillProfile ;;
--biome-table) main=BiomeTableCheck ;;
--modded-biomes) main=ModdedBiomeRender ;;
*) exit 2 ;;
esac
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx${CHECK_HEAP:-8G} -Djava.awt.headless=true ${JAVA_OPTS:-} -cp "$check_dir:$check_cp" "$main" "${@:2}"
