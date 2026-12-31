#!/usr/bin/env bash
# Builds libpolyg2p.so for the sideload app out of polyg2p 0.1.0 (Apache-2.0) and src/lib.rs.
# Needs Rust with these targets (rustup target add ...) and the Android NDK:
#   ANDROID_NDK=<ndk directory> ./build.sh
set -euo pipefail
cd "$(dirname "$0")"

SOURCE=https://files.pythonhosted.org/packages/source/p/polyg2p/polyg2p-0.1.0.tar.gz
SHA256=ff0e775e47548272b2ee62d4c79632fe0afbc8d6eddc63578d4b3c5085e65aad
API=23
declare -A ABIS=(
  [armv7-linux-androideabi]=armeabi-v7a
  [aarch64-linux-android]=arm64-v8a
  [i686-linux-android]=x86
)

mkdir -p build
if [ ! -d build/polyg2p-0.1.0 ]; then
  [ -f build/polyg2p.tar.gz ] || curl -fL -o build/polyg2p.tar.gz "$SOURCE"
  echo "$SHA256  build/polyg2p.tar.gz" | sha256sum -c -
  tar xzf build/polyg2p.tar.gz -C build
fi

BIN=$(echo "$ANDROID_NDK"/toolchains/llvm/prebuilt/*/bin)
[ -e "$BIN/clang.exe" ] && CMD=.cmd || CMD=
# The same results on every processor (see polyg2p's Cargo.toml).
export RUSTFLAGS="--cfg polyg2p_portable -C link-arg=-Wl,-z,max-page-size=16384"
for target in "${!ABIS[@]}"; do
  variable=CARGO_TARGET_$(echo "$target" | tr 'a-z-' 'A-Z_')_LINKER
  export "$variable=$BIN/${target/armv7-/armv7a-}$API-clang$CMD"
  cargo build --release --locked --target "$target" --target-dir build/target
  output=../../app/src/sideload/jniLibs/${ABIS[$target]}
  mkdir -p "$output"
  cp "build/target/$target/release/libpolyg2p.so" "$output/"
done
