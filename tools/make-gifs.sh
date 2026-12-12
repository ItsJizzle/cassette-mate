#!/bin/sh
# Turns the frames from ShowcaseGifs (app/build/renders/gifs/<name>/) into docs/showcase/<name>.gif. Needs ffmpeg.
#   ./gradlew testDebugUnitTest -Prenders --tests '*ShowcaseGifs*' && tools/make-gifs.sh
set -e
cd "$(dirname "$0")/.."
# name, width in the page's GIF
for set in load:640 eject:560 labels:560 lids:560 keys:560 meter:720; do
    name=${set%:*}; wide=${set#*:}
    ffmpeg -v error -y -framerate 25 -i "app/build/renders/gifs/$name/%04d.png" -vf \
        "scale=$wide:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=192:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle" \
        -loop 0 "docs/showcase/$name.gif"
done
