#!/usr/bin/env bash
# Downloads the Chatting jar for one Minecraft version into libs/ (compile-only dependency).
# usage: tools/fetch-chatting.sh <chatting version> <mc version>
set -euo pipefail
ver="$1"; mc="$2"
out="libs/chatting-${ver}+${mc}.jar"
mkdir -p libs
[ -f "$out" ] && exit 0

# Chatting's Modrinth project id (see Chatting's stonecutter.properties.toml)
api="https://api.modrinth.com/v2/project/8pJYUDNi/version"
json=$(curl -fsSL -G "$api" --data-urlencode "game_versions=[\"${mc}\"]")

echo "Versions Modrinth lists for Minecraft ${mc}:"
echo "$json" | jq -r '.[] | "  \(.version_number)  \(.loaders | join(","))"'

# newest version that mentions our Chatting version and is a Fabric build; else newest Fabric build
url=$(echo "$json" | jq -r --arg v "$ver" '
  [.[] | select(.loaders | index("fabric"))] as $f
  | (([$f[] | select(.version_number | contains($v))][0]) // $f[0])
  | .files | (map(select(.primary))[0] // .[0]) | .url // empty')

if [ -z "$url" ]; then
  echo "No Fabric Chatting build for Minecraft $mc found on Modrinth" >&2
  exit 1
fi
curl -fsSL "$url" -o "$out"
echo "saved $out from $url"
