#!/usr/bin/env bash
# Baut den Rust-Kern für Android und generiert die Kotlin-Bindings.
set -euo pipefail
cd "$(dirname "$0")/../core"
export PATH="$HOME/.cargo/bin:$PATH"

cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release
cargo run -q --bin uniffi-bindgen generate \
  --library target/aarch64-linux-android/release/libpeersnap_core.so \
  --language kotlin --no-format --out-dir ../app/src/main/java
