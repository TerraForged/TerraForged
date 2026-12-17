# Compiles the simulation and the tiling checks with plain javac and runs one of them:
#   bash checks/strathfall/tiling/run.sh TileRender <out.png> <seed> <tileX> <tileZ> <tilesAcross> [mode] [cellsPerPixel]
# Needs fastutil on FASTUTIL (a jar path); JAVA_OPTS passes -D settings such as -Dhalo=1024,2048,4096,8192.
set -eu
cd "$(dirname "$0")/../../.."
out=build/tiling/classes
mkdir -p "$out"
javac -nowarn -proc:none -cp "$FASTUTIL" -d "$out" src/main/java/com/terraforged/strathfall/world/*.java \
    src/main/java/com/terraforged/strathfall/tiles/*.java checks/strathfall/tiling/*.java
java -Xmx${CHECK_HEAP:-6G} -Djava.awt.headless=true ${JAVA_OPTS:-} -cp "$out:$FASTUTIL" "$@"
