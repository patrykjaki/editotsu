#!/usr/bin/env sh
set -e
HERE="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
if ! java -version 2>&1 | grep -qE 'version "(2[5-9]|[3-9][0-9])'; then
    echo "Editotsu needs Java 25 or newer." >&2
    exit 1
fi
exec java --enable-native-access=ALL-UNNAMED "-Deditotsu.start=$HERE/editotsu.sh" -cp "$HERE/lib/*" ani.dantotsu.linux.MainKt "$@"
