set -eu
cd "$(dirname "$0")/../.."
check_dir="$(mktemp -d "$PWD/build-strathfall-check.XXXXXX")"
trap 'rm -rf "$check_dir"' EXIT
fastutil="${FASTUTIL_JAR:-$(find "$HOME/.gradle" -name 'fastutil-8*.jar' ! -name '*min*' 2>/dev/null | head -1)}"
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -nowarn -proc:none -cp "$fastutil" -d "$check_dir" $(find src/main/java/com/terraforged/strathfall -name '*.java') checks/strathfall/*.java
mode="${1:---atlas}"
case "$mode" in
--atlas) main=AtlasRender ;;
*) exit 2 ;;
esac
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xmx${CHECK_HEAP:-8G} -Djava.awt.headless=true -cp "$check_dir:$fastutil" "$main" "${@:2}"
