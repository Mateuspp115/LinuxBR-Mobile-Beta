#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

curl --fail --silent --show-error --location --proto '=https' --tlsv1.2 \
  "https://skirsten.github.io/proot-portable-android-binaries/x86_64/proot" \
  -o "$TMP/proot"
chmod 700 "$TMP/proot"
export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"
cd "$ROOT"
./gradlew --no-daemon --max-workers=1 \
  -Dlinuxbr.proot.bin="$TMP/proot" \
  testDebugUnitTest --tests com.linuxbr.mobile.RootfsArchiveExtractorTest.integracao\ opt\ in\ cria\ sessao\ PRoot\ e\ executa\ ponte\ Android\ Linux
