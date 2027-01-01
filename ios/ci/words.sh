#!/bin/bash
# words.sh: polyg2p (Apache-2.0), which writes words in phonetic letters for the dub made on the device itself.
# Result: ios/app/Libs/polyg2p/<sdk>/libpolyg2p_ios.a. The same source and version as third_party/polyg2p/build.sh.
set -euo pipefail
cd "$(dirname "$0")/../native/polyg2p"
A=../../../third_party/polyg2p/build.sh; L=../../app/Libs/polyg2p
SOURCE=$(sed -nE 's/^SOURCE=//p' $A); SHA=$(sed -nE 's/^SHA256=//p' $A)
mkdir -p build
if [ ! -d build/polyg2p-0.1.0 ]; then
  curl -fsSL -o build/polyg2p.tar.gz "$SOURCE"
  echo "$SHA  build/polyg2p.tar.gz" | shasum -a 256 -c -
  tar xzf build/polyg2p.tar.gz -C build
fi
[ "${1:-}" = source ] && exit 0
export RUSTFLAGS="--cfg polyg2p_portable" IPHONEOS_DEPLOYMENT_TARGET=16.0
for p in aarch64-apple-ios:iphoneos aarch64-apple-ios-sim:iphonesimulator; do
  t=${p%%:*}
  rustup target add "$t" > /dev/null 2>&1
  cargo build --release --locked --target "$t" --target-dir build/target 2>&1 | tail -3
  mkdir -p "$L/${p##*:}"; cp "build/target/$t/release/libpolyg2p_ios.a" "$L/${p##*:}/"
done
ls -lh "$L"/*
