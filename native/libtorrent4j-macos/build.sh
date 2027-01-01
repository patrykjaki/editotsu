#!/usr/bin/env bash
# Builds libtorrent4j for Macs with Apple's chips. The published one brings its own OpenSSL, and hashing with it crashes here as it
# did on phones (../libtorrent4j-arm64-c2), so this is the same source with libtorrent's built-in hashing and without WebTorrent.
# try_signal.patch: libtorrent listens for faults of memory-mapped files and ended the whole app on every other one, but Java uses such
# faults in its normal work. Now they go on to Java.
# Needs Xcode's command line tools and the headers of OpenSSL 3 (only a version text comes from them): OPENSSL_ROOT.
set -euo pipefail
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
WORK=${1:?folder to build in}
SOURCE=${WORK}/libtorrent4j
export BOOST_ROOT=${WORK}/boost_1_90_0
export OPENSSL_ROOT=${OPENSSL_ROOT:-/opt/homebrew/opt/openssl@3.5}
export LIBTORRENT_ROOT=${SOURCE}/swig/deps/libtorrent
mkdir -p "${WORK}"
if [[ ! -d ${SOURCE} ]]; then
    git clone https://github.com/aldenml/libtorrent4j.git "${SOURCE}"
    git -C "${SOURCE}" checkout --detach da7d2403f06a0939bc2c51a88e67a6c4a85512ef
    git -C "${SOURCE}" submodule update --init
    git -C "${LIBTORRENT_ROOT}" submodule update --init --recursive deps/try_signal deps/libdatachannel deps/json
fi
[[ $(git -C "${SOURCE}" rev-parse HEAD) == da7d2403f06a0939bc2c51a88e67a6c4a85512ef ]]
[[ $(git -C "${LIBTORRENT_ROOT}" rev-parse HEAD) == 24a3adf35d3e689bde700371337aad61b160bafa ]]
if [[ ! -d ${BOOST_ROOT} ]]; then
    curl -fL -o "${WORK}/boost.tar.gz" https://archives.boost.io/release/1.90.0/source/boost_1_90_0.tar.gz
    echo "5e93d582aff26868d581a52ae78c7d8edf3f3064742c6e77901a1f18a437eea9  ${WORK}/boost.tar.gz" | shasum -a 256 -c -
    tar xzf "${WORK}/boost.tar.gz" -C "${WORK}"
fi
git -C "${LIBTORRENT_ROOT}/deps/try_signal" checkout -q -- .
git -C "${LIBTORRENT_ROOT}/deps/try_signal" apply "${HERE}/try_signal.patch"
[[ -x ${BOOST_ROOT}/b2 ]] || (cd "${BOOST_ROOT}" && ./bootstrap.sh --with-toolset=clang)

sed -e '/CP1.5-B\|The first productionization\|validated C2\|^ *<cxxflags>-O0\|<optimization>off/d' \
    "${HERE}/../libtorrent4j-arm64-c2/overlays/swig/Jamfile" > "${SOURCE}/swig/Jamfile"
install -m 0644 "${HERE}/arm64-config.jam" "${SOURCE}/swig/config/editotsu-macos-arm64.jam"
cd "${SOURCE}/swig"
"${BOOST_ROOT}/b2" -d0 -j"${JOBS:-6}" --user-config=config/editotsu-macos-arm64.jam variant=release asserts=production \
    toolset=darwin-arm64 target-os=darwin architecture=arm address-model=64 location=bin/editotsu/macos-arm64
strip -x bin/editotsu/macos-arm64/libtorrent4j.dylib
install_name_tool -id @rpath/libtorrent4j.dylib bin/editotsu/macos-arm64/libtorrent4j.dylib
codesign --force --sign - bin/editotsu/macos-arm64/libtorrent4j.dylib
if nm -u bin/editotsu/macos-arm64/libtorrent4j.dylib | grep -E '_(EVP|SSL)_'; then echo "OpenSSL got in" >&2; exit 1; fi
otool -L bin/editotsu/macos-arm64/libtorrent4j.dylib
cp bin/editotsu/macos-arm64/libtorrent4j.dylib "${WORK}/libtorrent4j.dylib"

# What the desktop app takes: kmp/desktop/libs
PACK=${WORK}/pack
rm -rf "${PACK}" "${WORK}/libtorrent4j-macos-arm64-2.1.0-39-built-in-crypto.jar"
mkdir -p "${PACK}/lib/arm64"
cp "${WORK}/libtorrent4j.dylib" "${PACK}/lib/arm64/"
cp "${SOURCE}"/LICENSE* "${PACK}/"
(cd "${PACK}" && zip -X -q -9 -r "${WORK}/libtorrent4j-macos-arm64-2.1.0-39-built-in-crypto.jar" .)
