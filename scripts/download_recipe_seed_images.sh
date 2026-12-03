#!/usr/bin/env bash
set -euo pipefail

DEST="core/data/src/main/assets/recipe_seed"
mkdir -p "$DEST"

download() {
  local file_name="$1"
  local url="$2"
  local output="$DEST/$file_name"
  curl --fail --location --silent --show-error --retry 4 --retry-all-errors \
    --connect-timeout 20 --max-time 90 "$url" -o "$output"
  test -s "$output"
  test "$(wc -c < "$output")" -gt 10000
  file "$output" | grep -Eqi 'JPEG image data'
  echo "Bundled $file_name: $(wc -c < "$output") bytes"
}

download "REC-004-hero.jpg" "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/03/Ratatouille-Dish.jpg/1280px-Ratatouille-Dish.jpg"
download "REC-004-step-1.jpg" "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f4/20170329_ratatouille-debut-cuisson.jpg/1280px-20170329_ratatouille-debut-cuisson.jpg"
download "REC-007-hero.jpg" "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/70/An_omelette.jpg/1280px-An_omelette.jpg"
download "REC-016-hero.jpg" "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/c5/Boeuf_Bourguignon.JPG/1280px-Boeuf_Bourguignon.JPG"
download "REC-016-step-4.jpg" "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/8d/11Pr%C3%A9parationBoeufBourguignon.jpg/1280px-11Pr%C3%A9parationBoeufBourguignon.jpg"
download "REC-017-hero.jpg" "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7c/Onion_Soup.JPG/1280px-Onion_Soup.JPG"
