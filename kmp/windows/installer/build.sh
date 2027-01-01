#!/bin/bash
# The installer with everything in it: out/Editotsu-<version>-windows-x64-setup.exe. Run it in Git Bash, on Windows:
#   kmp/windows/installer/build.sh -PappVersion=2.0.0-alpha01
# It fetches Java, libmpv and NSIS by itself (parts.env). The rest of what it is given goes to Gradle.
set -eo pipefail
cd "$(dirname "$0")"
here=$PWD
source parts.env

version=2.0.0
for word in "$@"; do case $word in -PappVersion=*) version=${word#*=} ;; esac; done
# Windows wants four numbers: 2.0.0-alpha01 is 2.0.0.1, and what comes later has a higher last one.
if [[ ! $version =~ ^([0-9]+\.[0-9]+\.[0-9]+)(-(alpha|beta|rc)([0-9]{1,2}))?$ ]]; then echo "Not a version: $version" >&2; exit 1; fi
case ${BASH_REMATCH[3]} in alpha) step=0 ;; beta) step=100 ;; rc) step=200 ;; *) step=300 ;; esac
numbers=${BASH_REMATCH[1]}.$((step + 10#${BASH_REMATCH[4]:-0}))

# fetch address sum: says where the file is
fetch() {
    local file=cache/$2
    if [ ! -f "$file" ]; then
        mkdir -p cache
        curl -fsSL --retry 3 --connect-timeout 30 -o "$file.part" "$1"
        echo "$2 *$file.part" | sha256sum -c --quiet - >&2 || { rm "$file.part"; echo "Another file than the one that was tried: $1" >&2; return 1; }
        mv "$file.part" "$file"
    fi
    echo "$file"
}
java=$(fetch "$JAVA_URL" "$JAVA_SHA256")
mpv=$(fetch "$MPV_URL" "$MPV_SHA256")
nsis=$(fetch "$NSIS_URL" "$NSIS_SHA256")

rm -rf work out
mkdir -p work/java work/mpv work/nsis out
# Windows' own, which also reads zip and 7z. Git's can't, and not every Git Bash has unzip.
tar="$SYSTEMROOT/System32/tar.exe"
"$tar" -xf "$java" -C work/java
"$tar" -xf "$nsis" -C work/nsis
"$tar" -xf "$mpv" -C work/mpv libmpv-2.dll

EDITOTSU_VERSION=$version EDITOTSU_NUMBERS=$numbers bash ../build.sh "$@" -PwindowsJava="$(cygpath -m "$here"/work/java/*/)" -PwindowsMpv="$(cygpath -m "$here/work/mpv")"

app=../out/Editotsu
# For the folder that is unpacked by hand.
rm "$app"/*.bat "$app/java/README.txt" "$app/resources/README.txt"
mkdir "$app/licences"
cp licences/* ../../../LICENSE.md "$app/licences/"
printf '\nThis version came with\n%s\n%s\n' "$JAVA_URL" "$MPV_URL" >> "$app/licences/README.txt"

# The uninstaller removes what was installed, by name. Somebody's own files in the folder stay.
(cd "$app"
 find . -type f | sed 's|^\./||; s|/|\\|g; s|\$|$$|g; s|.*|Delete "$INSTDIR\\&"|'
 find . -mindepth 1 -depth -type d | sed 's|^\./||; s|/|\\|g; s|\$|$$|g; s|.*|RMDir "$INSTDIR\\&"|') > work/remove.nsh
powershell -NoProfile -ExecutionPolicy Bypass -File art.ps1 work
work/nsis/*/makensis.exe -V2 -INPUTCHARSET UTF8 "-DVERSION=$version" "-DNUMBERS=$numbers" "-DSIZE=$(du -sk "$app" | cut -f1)" Editotsu.nsi
rm -rf work
ls -l out
