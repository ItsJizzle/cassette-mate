#!/bin/sh
# Remakes the picture lids. Needs a JDK (17 or later) and cwebp (brew install webp). Takes a few minutes.
set -e
cd "$(dirname "$0")/../.."
out=build/lids
mkdir -p "$out" app/src/main/assets/lids
java -Djava.awt.headless=true -Xmx4g tools/lids/Lids.java app/src/main/assets/fonts "$out"
for n in silver cream red black splash sports curve slot; do
    cwebp -quiet -q 90 -alpha_q 100 "$out/${n}_layer.png" -o "app/src/main/assets/lids/$n.webp"
done
