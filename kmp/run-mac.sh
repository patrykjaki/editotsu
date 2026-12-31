#!/bin/sh
# Builds the Mac app and opens it.
set -e
cd "$(dirname "$0")"
./gradlew :desktop:createDistributable -Pcompose.desktop.packaging.checkJdkVendor=false --max-workers=2
open -n desktop/build/compose/binaries/main/app/Editotsu.app
