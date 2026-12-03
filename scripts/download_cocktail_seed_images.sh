#!/usr/bin/env bash
set -euo pipefail

DEST="app/src/main/assets/cocktail_seed"
mkdir -p "$DEST"

download() {
  local id="$1"
  local url="$2"
  local output="$DEST/$id.jpg"
  curl --fail --location --silent --show-error --retry 4 --retry-all-errors \
    --connect-timeout 20 --max-time 90 "$url" -o "$output"
  test -s "$output"
  test "$(wc -c < "$output")" -gt 2048
  file "$output" | grep -Eqi 'JPEG image data|PNG image data|Web/P image'
  echo "Bundled $id: $(wc -c < "$output") bytes"
}

download BVC-001 "https://commons.wikimedia.org/wiki/Special:FilePath/Negroni_served_in_Vancouver_BC.jpg"
download BVC-002 "https://commons.wikimedia.org/wiki/Special:FilePath/Oldfashioned-cocktail.png"
download BVC-003 "https://commons.wikimedia.org/wiki/Special:FilePath/Dry_Martini-2.jpg"
download BVC-004 "https://commons.wikimedia.org/wiki/Special:FilePath/Whiskey_Sour_Served_Up.jpg"
download BVC-005 "https://commons.wikimedia.org/wiki/Special:FilePath/Daiquiri%2C_Floridita_bar%2C_Havana%2C_Cuba.jpg"
download BVC-006 "https://commons.wikimedia.org/wiki/Special:FilePath/MargaritaReal.jpg"
download BVC-007 "https://commons.wikimedia.org/wiki/Special:FilePath/Mojito%2C_Mazatl%C3%A1n%2C_30_de_noviembre_de_2022.jpg"
download BVC-008 "https://commons.wikimedia.org/wiki/Special:FilePath/Aperol_Spritz_-_July_2024_-_Sarah_Stierch.jpg"
download BVC-009 "https://commons.wikimedia.org/wiki/Special:FilePath/Espresso_martini_-_November_2024_-_Sarah_Stierch.jpg"
download BVC-010 "https://commons.wikimedia.org/wiki/Special:FilePath/French_75.jpg"
download BVC-011 "https://commons.wikimedia.org/wiki/Special:FilePath/Canadia-style_Shirley_Temple.jpg"
download BVC-012 "https://commons.wikimedia.org/wiki/Special:FilePath/Drinks_-_Virgin_Mojito%2C_Orange_Juice.jpg"
