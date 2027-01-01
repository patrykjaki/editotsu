#!/usr/bin/env sh
set -e
HERE="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
exec java --enable-native-access=ALL-UNNAMED -cp "$HERE/lib/*" ani.dantotsu.linux.MainKt "$@"
