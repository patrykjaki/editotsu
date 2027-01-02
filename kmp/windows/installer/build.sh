#!/bin/bash
# The installer with everything in it: out/Editotsu-<version>-windows-x64-setup.exe. Run it in Git Bash, on Windows:
#   kmp/windows/installer/build.sh -PappVersion=2.0.0-alpha01
# It fetches Java and NSIS (parts.env) and the newest libmpv by itself. The rest of what it is given goes to Gradle.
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
        echo "$2 *$file.part" | sha256sum -c --quiet - >&2 || { rm "$file.part"; echo "Not the file it should be: $1" >&2; return 1; }
        mv "$file.part" "$file"
    fi
    echo "$file"
}
# newest_mpv: address and sum of the newest LGPL build, as GitHub gives them. Its releases are gone after 30 days, so none can be named here.
# GitHub answers only a few questions an hour from one address without a GITHUB_TOKEN, and Actions' computers share theirs.
newest_mpv() {
    powershell -NoProfile -Command '
        $ErrorActionPreference = "Stop"; $ProgressPreference = "SilentlyContinue"
        $who = if ($env:GITHUB_TOKEN) { @{ Authorization = "Bearer $env:GITHUB_TOKEN" } } else { @{} }
        $newest = Invoke-RestMethod https://api.github.com/repos/zhongfly/mpv-winbuild/releases/latest -Headers $who
        $file = @($newest.assets | Where-Object name -match "^mpv-dev-lgpl-x86_64-\d+-git-\w+\.7z$")
        if ($file.Count -ne 1 -or $file[0].digest -notmatch "^sha256:[0-9a-f]{64}$") { throw "No libmpv in $($newest.html_url)" }
        "$($file[0].browser_download_url) $($file[0].digest.Substring(7))"' | tr -d '\r'
}
java=$(fetch "$JAVA_URL" "$JAVA_SHA256")
newest=$(newest_mpv)
read -r mpv_url mpv_sha256 <<< "$newest"
echo "libmpv: $mpv_url"
mpv=$(fetch "$mpv_url" "$mpv_sha256")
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
printf '\nThis version came with\n%s\n%s\n' "$JAVA_URL" "$mpv_url" >> "$app/licences/README.txt"

# The uninstaller removes what was installed, by name. Somebody's own files in the folder stay.
(cd "$app"
 find . -type f | sed 's|^\./||; s|/|\\|g; s|\$|$$|g; s|.*|Delete "$INSTDIR\\&"|'
 find . -mindepth 1 -depth -type d | sed 's|^\./||; s|/|\\|g; s|\$|$$|g; s|.*|RMDir "$INSTDIR\\&"|') > work/remove.nsh
powershell -NoProfile -ExecutionPolicy Bypass -File art.ps1 work
work/nsis/*/makensis.exe -V2 -INPUTCHARSET UTF8 "-DVERSION=$version" "-DNUMBERS=$numbers" "-DSIZE=$(du -sk "$app" | cut -f1)" Editotsu.nsi
rm -rf work
ls -l out
