#!/bin/sh
set -e
SDK=${SDK:-$HOME/sdk/android-33.jar}
# The inference engine's Android package (.aar): its classes go into the code, its arm64 libraries into lib/.
ENGINE=${ENGINE:?say where the engine package is: ENGINE=<path to the .aar>}
NAME=${1:-magpie-0.1.7}
OUT=$PWD/out
rm -rf build "$OUT"; mkdir -p build/classes build/gen build/assets/modules "$OUT"

# The package carries the ways and the language modules beside the code.
cp assets/*.txt assets/*.json build/assets/

# The engine: its classes lowered to the class version this dexer reads (they use nothing newer),
# its libraries for 64-bit ARM phones only.
mkdir -p build/engine/classes build/lib/arm64-v8a
unzip -q -o "$ENGINE" classes.jar 'jni/arm64-v8a/*.so' -d build/engine
(cd build/engine/classes && unzip -q -o ../classes.jar)
for f in $(find build/engine/classes -name '*.class'); do
  printf '\000\064' | dd of="$f" bs=1 seek=6 count=2 conv=notrunc 2>/dev/null
done
cp build/engine/jni/arm64-v8a/*.so build/lib/arm64-v8a/
cp modules/ru.txt build/assets/modules/ru.txt

aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$SDK"
javac -source 8 -target 8 -bootclasspath "$SDK" -classpath "$SDK:build/engine/classes" \
  -d build/classes -encoding UTF-8 -nowarn \
  $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes build/engine/classes
aapt package -f -M AndroidManifest.xml -S res -A build/assets -I "$SDK" -F build/base.apk
cd build && aapt add -f base.apk classes.dex lib/arm64-v8a/*.so >/dev/null && cd ..
zipalign -f 4 build/base.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KSPASS" \
  --out "$OUT/$NAME.apk" build/aligned.apk
apksigner verify --print-certs "$OUT/$NAME.apk" | grep -i 'SHA-256 digest'
ls -la "$OUT/$NAME.apk"
