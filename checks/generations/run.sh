set -eu
cd "$(dirname "$0")/../.."
: "${FASTUTIL_JAR:?Set FASTUTIL_JAR to Minecraft FastUtil jar}"
check_dir="$(mktemp -d "$PWD/build-generation-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -cp "$FASTUTIL_JAR" -d "$check_dir" src/main/java/com/terraforged/mod/util/storage/TwoGenerationCache.java checks/generations/GenerationCheck.java
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$check_dir:$FASTUTIL_JAR" GenerationCheck
