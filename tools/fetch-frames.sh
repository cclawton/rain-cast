#!/bin/sh
# Save every radar's recent frames from BoM's anonymous FTP, for the backtest.
#   tools/fetch-frames.sh frames/128        128 km images
#   tools/fetch-frames.sh frames/256 2      256 km images
#   ./gradlew :nowcast:backtest -Pframes="$PWD/frames/128"
set -eu
dir=${1:?usage: fetch-frames.sh <dir> [range digit: 2=256km 3=128km]}
digit=${2:-3}
base=ftp://ftp.bom.gov.au/anon/gen/radar/
mkdir -p "$dir" && cd "$dir"
curl -sS --list-only "$base" | grep -E "^IDR[0-9]{2,3}$digit\.T\.[0-9]{12}\.png$" |
    sed "s|.*|url = \"$base&\"\noutput = \"&\"|" | curl -sS -K -
echo "$(ls | wc -l) frames in $dir"
