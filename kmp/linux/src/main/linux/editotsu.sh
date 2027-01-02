#!/usr/bin/env sh
set -e
HERE="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
if ! java -version 2>&1 | grep -qE 'version "(2[5-9]|[3-9][0-9])'; then
    echo "Editotsu needs Java 25 or newer." >&2
    exit 1
fi
# The torrent library takes over signals Java works with. Java's own libjsig lets both have them.
JSIG="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java\.home = //p')/lib/libjsig.so"
if [ -f "$JSIG" ]; then export LD_PRELOAD="$JSIG${LD_PRELOAD:+:$LD_PRELOAD}"; fi
exec java --enable-native-access=ALL-UNNAMED "-Djpackage.app-version=$(cat "$HERE/version")" "-Deditotsu.start=$HERE/editotsu.sh" -cp "$HERE/lib/*" ani.dantotsu.linux.MainKt "$@"
