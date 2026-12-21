#!/usr/bin/env bash
# Checks the generated biomes against vanilla's, and any mod jars or datapack folders given, for a feature order cycle.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
jar="${MINECRAFT_JAR:-$(ls "$HOME"/.gradle/caches/neoformruntime/artifacts/minecraft_1.21.11_client.jar 2>/dev/null | head -1)}"
if [ -z "$jar" ]; then
    echo "Set MINECRAFT_JAR to a 1.21.11 client or server jar" >&2
    exit 2
fi
python "$root/checks/features/check.py" "$jar" "$root/generated/resources/default" "$@"
