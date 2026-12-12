#!/usr/bin/env bash
# Downloads the Chatting jar for one Minecraft version into libs/ (compile-only dependency).
# usage: tools/fetch-chatting.sh <chatting version> <mc version>
set -euo pipefail
ver="$1"; mc="$2"
out="libs/chatting-${ver}+${mc}.jar"
mkdir -p libs
[ -f "$out" ] && exit 0

url=$(curl -fsSL -G "https://api.modrinth.com/v2/project/chatting/version" \
    --data-urlencode "loaders=[\"fabric\"]" \
    --data-urlencode "game_versions=[\"${mc}\"]" \
  | jq -r --arg v "$ver" '[.[] | select(.version_number | startswith($v))][0].files | (map(select(.primary))[0] // .[0]).url')

if [ -z "$url" ] || [ "$url" = "null" ]; then
  echo "No Chatting $ver build for Minecraft $mc found on Modrinth" >&2
  exit 1
fi
curl -fsSL "$url" -o "$out"
echo "saved $out"
