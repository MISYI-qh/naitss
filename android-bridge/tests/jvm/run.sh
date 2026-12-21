#!/usr/bin/env bash
# Uji JNI di PC dengan JVM (tanpa Android): butuh Java 11+ dan cargo.
set -e
cd "$(dirname "$0")/../.."
cargo build
java -Djava.library.path=target/debug tests/jvm/Harness.java
