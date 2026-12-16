set -eu
cd "$(dirname "$0")/../.."
: "${FASTUTIL_JAR:?Set FASTUTIL_JAR to Minecraft FastUtil jar}"
check_dir="$(mktemp -d "$PWD/build-library-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -cp "$FASTUTIL_JAR" -d "$check_dir" libraries/Engine/src/main/java/com/terraforged/engine/concurrent/cache/map/{LongMap,LoadBalanceLongMap}.java checks/libraries/MapCheck.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$FASTUTIL_JAR" MapCheck
noise_classes="libraries/Noise2D/build/classes/java/main:libraries/Cereal/build/classes/java/main"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -cp "$noise_classes" -d "$check_dir" libraries/Noise2D/src/main/java/com/terraforged/noise/modifier/Cache.java checks/libraries/NoiseCheck.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$noise_classes" NoiseCheck
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -cp "$FASTUTIL_JAR" -d "$check_dir" libraries/Engine/src/main/java/com/terraforged/engine/concurrent/cache/map/{LongMap,GenerationalLongMap}.java libraries/Engine/src/main/java/com/terraforged/engine/concurrent/cache/{Cache,SafeCloseable}.java checks/libraries/GenerationCheck.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$FASTUTIL_JAR" GenerationCheck
