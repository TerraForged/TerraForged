set -eu
if [ "$#" -ne 2 ]; then
    printf '%s\n' 'Usage: bash tools/profile-server.sh <server-pid> <recording.jfr>' >&2
    exit 2
fi
profile_pid="$1"
profile_output="$2"
case "$profile_pid" in
    ''|*[!0-9]*) exit 2 ;;
esac
profile_jcmd="${JAVA_HOME:+$JAVA_HOME/bin/}jcmd"
"$profile_jcmd" "$profile_pid" VM.command_line
"$profile_jcmd" "$profile_pid" JFR.start name=terraforged settings=profile filename="$profile_output" dumponexit=true maxsize=256m
printf '%s\n' 'Run the controlled chunk-generation workload now, then stop the recording with:'
printf '%s %s JFR.stop name=terraforged\n' "$profile_jcmd" "$profile_pid"
