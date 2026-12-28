#!/bin/sh
# Bootstrap the official wrapper on first use. Check it before executing it.
set -eu
root=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
jar="$root/gradle/wrapper/gradle-wrapper.jar"
sha=2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046
verify() {
    if command -v sha256sum >/dev/null; then
        sum=$(sha256sum "$1")
    else
        sum=$(shasum -a 256 "$1")
    fi
    [ "${sum%% *}" = "$sha" ] || { echo 'Wrapper checksum mismatch' >&2; exit 1; }
}
if [ ! -f "$jar" ]; then
    tmp=$(mktemp "$jar.XXXXXX")
    trap 'rm -f "$tmp"' EXIT
    curl -fsSL https://raw.githubusercontent.com/gradle/gradle/v8.11.1/gradle/wrapper/gradle-wrapper.jar -o "$tmp"
    verify "$tmp"
    mv "$tmp" "$jar"
fi
verify "$jar"
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -classpath "$jar" org.gradle.wrapper.GradleWrapperMain "$@"
