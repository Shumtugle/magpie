#!/bin/sh
# Runs every probe against the tree. Start it from the folder that holds test/:
# the repository's root, or a move folder with magpie/ beside test/.
# JSON is the real library on the JVM (the platform jar has only stubs): JSON=<its jar>.
# Outputs land in $1 (default /tmp/st-magpie).
set -e
OUTD=${1:-/tmp/st-magpie}
SDK=${SDK:-$HOME/sdk/android-33.jar}
JSON=${JSON:-$HOME/sdk/json.jar}
# The inference engine's package, whose classes the code is compiled against (nothing here runs them).
ENGINE=${ENGINE:?say where the engine package is: ENGINE=<path to the .aar>}
RUN=$(mktemp -d)
mkdir -p "$RUN/engine" && unzip -q -o "$ENGINE" classes.jar -d "$RUN/engine"
if [ -d magpie/src ]; then TREE=magpie; else TREE=.; fi
S=$TREE/src/io/github/shumtugle/magpie
F=$(ls $S/*.java | grep -v -e Main.java -e Scale.java -e Bloom.java -e Blob.java -e Glyph.java -e Flow.java -e Handout.java -e Pie.java)
rm -rf "$OUTD"; mkdir -p "$OUTD"
javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp "$JSON:$SDK:$RUN/engine/classes.jar" -d "$RUN" $F test/io/github/shumtugle/magpie/*.java 2>&1 \
  | grep -v '^Note\|^warning\|^1 warning\|Picked up' | head -20 || true
for p in $(ls test/io/github/shumtugle/magpie/ | sed 's/.java//'); do
  java -Dstdout.encoding=UTF-8 -Dtree=$TREE -cp "$RUN:$JSON:$SDK" io.github.shumtugle.magpie.$p > "$OUTD/$p.out" 2>&1 || true
  echo "$p: $(grep -c FAIL "$OUTD/$p.out" || true) fails, $(grep -c '^  ok' "$OUTD/$p.out" || true) ok, $(grep -q '^ALL OK' "$OUTD/$p.out" && echo 'ALL OK' || echo 'NOT FINISHED')"
done
rm -rf "$RUN"
