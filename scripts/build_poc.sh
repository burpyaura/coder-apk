#!/usr/bin/env bash
# Build the standalone proot proof-of-concept APK (targetSdk 30).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  export JAVA_HOME="$ROOT/tools/jdk-17.0.21.1+2"
fi
export PATH="$JAVA_HOME/bin:$PATH"

python3 scripts/fetch_proot.py poc/lib/arm64-v8a

rm -rf build/poc
mkdir -p build/poc/classes build/poc/dex out
javac -source 8 -target 8 -cp tools/android.jar -d build/poc/classes \
  poc/src/com/coder/prootpoc/MainActivity.java
java -cp tools/r8.jar com.android.tools.r8.D8 --min-api 26 --lib tools/android.jar \
  --output build/poc/dex build/poc/classes/com/coder/prootpoc/*.class

java -jar tools/apktool.jar b poc -o build/poc/poc-u.apk
(cd build/poc/dex && zip -q -j ../poc-u.apk classes.dex)

rm -rf out/poc-sign
java -jar tools/uber-apk-signer.jar -a build/poc/poc-u.apk -o out/poc-sign
cp out/poc-sign/poc-u-aligned-debugSigned.apk out/Coder-ProotPoC.apk
ls -l out/Coder-ProotPoC.apk
