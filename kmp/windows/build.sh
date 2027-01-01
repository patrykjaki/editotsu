#!/bin/bash
# The app with its program for Windows, ready to start: out/Editotsu/Editotsu.exe. Run it in Git Bash, on Windows. It takes what
# :desktop:windowsZip takes: -PwindowsJava=unpacked JRE for Windows, -PwindowsMpv=folder with libmpv-2.dll
set -e
cd "$(dirname "$0")"
rm -rf out
# The installer gives a version.
"${DOTNET:-dotnet}" publish Editotsu.csproj -c Release -p:Platform=x64 -o out/program ${EDITOTSU_VERSION:+-p:Version=$EDITOTSU_VERSION -p:FileVersion=$EDITOTSU_NUMBERS}
(cd .. && ./gradlew :desktop:windowsZip "$@")
# Windows' own reads zip, and not every Git Bash has unzip.
"$SYSTEMROOT/System32/tar.exe" -xf ../desktop/build/Editotsu-windows-test.zip -C out
cp -r out/program/. out/Editotsu/
rm -r out/program
echo "$PWD/out/Editotsu/Editotsu.exe"
