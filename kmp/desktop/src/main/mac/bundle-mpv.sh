#!/bin/sh
# Bundles libmpv.2.dylib and its non-system transitive dylibs into $1 with @loader_path install names.
set -e
DEST="$1"
SRC="${2:-/opt/homebrew/lib/libmpv.2.dylib}"
[ -f "$SRC" ] || { echo "libmpv not found at $SRC; skipping bundle" >&2; exit 0; }

mkdir -p "$DEST"

# Recursively copy all /opt/homebrew and /usr/local dependencies.
QUEUE="$SRC"
SEEN=""

copy_deps() {
    local target="$1"
    local base="$(basename "$target")"
    case " $SEEN " in *" $base "*) return ;; esac
    SEEN="$SEEN $base"
    local out="$DEST/$base"
    cp -fL "$target" "$out"
    chmod u+w "$out"
    install_name_tool -id "@loader_path/$base" "$out" 2>/dev/null || true

    local deps
    deps="$(otool -L "$out" | tail -n +2 | awk '{print $1}')"
    for dep in $deps; do
        case "$dep" in
            /System/*|/usr/lib/*|@loader_path/*|@executable_path/*) continue ;;
            /opt/homebrew/*|/usr/local/*)
                local dep_base="$(basename "$dep")"
                install_name_tool -change "$dep" "@loader_path/$dep_base" "$out" 2>/dev/null || true
                copy_deps "$dep"
                ;;
            @rpath/*)
                local dep_base="$(basename "$dep")"
                local resolved=""
                for dir in /opt/homebrew/lib /usr/local/lib "$(dirname "$target")"; do
                    if [ -f "$dir/$dep_base" ]; then resolved="$dir/$dep_base"; break; fi
                done
                if [ -n "$resolved" ]; then
                    install_name_tool -change "$dep" "@loader_path/$dep_base" "$out" 2>/dev/null || true
                    copy_deps "$resolved"
                fi
                ;;
        esac
    done
}

copy_deps "$SRC"

# Apple Silicon requires ad-hoc signing after install_name_tool modifies Mach-O headers.
for lib in "$DEST"/*.dylib; do
    [ -f "$lib" ] || continue
    codesign --force --sign - "$lib" >/dev/null 2>&1
done
