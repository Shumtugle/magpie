#!/bin/sh
# Runs every probe against the tree. Start it from the folder that holds test/:
# the repository's root, or a move folder with magpie/ beside test/.
# JSON is the real library on the JVM (the platform jar has only stubs): JSON=<its jar>.
# Outputs land in $1 (default /tmp/st-magpie).
set -e
OUTD=${1:-/tmp/st-magpie}
SDK=${SDK:-$HOME/sdk/android-33.jar}
JSON=${JSON:-$HOME/sdk/json.jar}
RUN=$(mktemp -d)
if [ -d magpie/src ]; then TREE=magpie; else TREE=.; fi
S=$TREE/src/io/github/shumtugle/magpie
F=$(ls $S/*.java $TREE/src/io/github/shumtugle/machine/*.java | grep -v -e Main.java -e Scale.java -e Bloom.java -e Blob.java -e Glyph.java -e Flow.java -e Handout.java -e Pie.java -e Sound.java -e Aloud.java)
rm -rf "$OUTD"; mkdir -p "$OUTD"
say() {
  echo "$1: $(grep -c '^  FAIL' "$OUTD/$1.out" || true) fails, $(grep -c '^  ok' "$OUTD/$1.out" || true) ok, $(grep -q '^ALL OK' "$OUTD/$1.out" && echo 'ALL OK' || echo 'NOT FINISHED')"
}
javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp "$JSON:$SDK" -d "$RUN" $F test/io/github/shumtugle/magpie/*.java 2>&1 \
  | grep -v '^Note\|^warning\|^1 warning\|Picked up' | head -20 || true
for p in $(ls test/io/github/shumtugle/magpie/ | sed 's/.java//'); do
  java -Dstdout.encoding=UTF-8 -Dtree=$TREE -cp "$RUN:$JSON:$SDK" io.github.shumtugle.magpie.$p > "$OUTD/$p.out" 2>&1 || true
  say "$p"
done
rm -rf "$RUN"

# From end to end over a small stand-in for the phone (test/phone): gatherings, over a web of this
# machine's own; and the reading aloud, over an engine that only writes down what it is given.
for one in gather:Gathering aloud:Voice; do
  dir=${one%%:*}
  p=${one#*:}
  RUN=$(mktemp -d)
  javac -nowarn -encoding UTF-8 -source 8 -target 8 -implicit:class -cp "$JSON:$SDK" \
    -sourcepath "test/phone:$TREE/src:test/$dir" -d "$RUN" test/$dir/io/github/shumtugle/magpie/$p.java 2>&1 \
    | grep -v '^Note\|^warning\|warnings\?$\|Picked up' | head -20 || true
  timeout 90 java -Dstdout.encoding=UTF-8 -Dtree=$TREE -cp "$RUN:$JSON:$SDK" io.github.shumtugle.magpie.$p > "$OUTD/$p.out" 2>&1 || true
  say $p
  rm -rf "$RUN"
done
