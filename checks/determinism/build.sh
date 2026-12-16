set -eu
cd "$(dirname "$0")"
: "${JAVA_HOME:?Set JAVA_HOME to JDK 21}"
mkdir -p ../../build/manual-determinism
"$JAVA_HOME/bin/javac" -d ../../build/manual-determinism StageAgent.java Attach.java
printf 'Agent-Class: StageAgent\n\n' > ../../build/manual-determinism/MANIFEST.MF
"$JAVA_HOME/bin/jar" cfm ../../build/manual-determinism/agent.jar ../../build/manual-determinism/MANIFEST.MF -C ../../build/manual-determinism StageAgent.class
