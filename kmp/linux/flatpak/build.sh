#!/bin/bash
# The Flatpak as one file: out/Editotsu-<version>-linux-x64.flatpak. It needs Java 25, the Android SDK, and org.flatpak.Builder from Flathub.
#   kmp/linux/flatpak/build.sh -PappVersion=2.0.0-alpha01
# What it is given goes to Gradle.
set -eo pipefail
cd "$(dirname "$0")"

version=2.0.0
for word in "$@"; do case $word in -PappVersion=*) version=${word#*=} ;; esac; done
if [[ ! $version =~ ^[0-9]+\.[0-9]+\.[0-9]+(-(alpha|beta|rc)[0-9]{2})?$ ]]; then echo "Not a version: $version" >&2; exit 1; fi
# From inside of a toolbox, Flatpak is outside.
command -v flatpak > /dev/null || flatpak() { flatpak-spawn --host --directory="$PWD" flatpak "$@"; }

(cd ../.. && ./gradlew :linux:linuxZip "$@")
rm -rf Editotsu out
mkdir out
unzip -q ../build/Editotsu-linux-test.zip
flatpak run org.flatpak.Builder --user --force-clean --repo=out/repo build-dir ani.editotsu.desktop.yml
flatpak build-bundle --runtime-repo=https://dl.flathub.org/repo/flathub.flatpakrepo out/repo "out/Editotsu-$version-linux-x64.flatpak" ani.editotsu.desktop
rm -rf out/repo
