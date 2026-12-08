#!/usr/bin/env bash
# Baut den Rust-Kern für Android und generiert die Kotlin-Bindings.
set -euo pipefail
cd "$(dirname "$0")/../core"
export PATH="$HOME/.cargo/bin:$PATH"

cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release
# iroh/iroh-relay deklarieren selbst cdylib; cargo-ndk kopiert sie mit. Sie sind in libpeersnap_core.so schon enthalten.
find ../app/src/main/jniLibs -name '*.so' ! -name 'libpeersnap_core.so' -delete
# Bindings aus dem Host-Build lesen: die gestrippten Android-Libs enthalten die UniFFI-Metadaten nicht mehr.
cargo build -q
cargo run -q --bin uniffi-bindgen generate \
  --library target/debug/libpeersnap_core.so \
  --language kotlin --no-format --out-dir ../app/src/main/java
