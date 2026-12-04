#!/bin/bash
# Sign an aligned APK with the Cryndal release key.
#
# The key material lives outside the repository (default: $HOME/Keystores/cryndal)
# and is never committed. The Cryndal Browser uses a single key: the package name
# is com.cryndal.browser, a separate app from the old com.skyble.browser, so no
# rotation lineage is needed.
#
# Configuration:
#   CRYNDAL_SIGNING_DIR   directory holding the keystore (default: $HOME/Keystores/cryndal)
#   CRYNDAL_KS, CRYNDAL_PASS, CRYNDAL_ALIAS
#
# Values not set in the environment come from cryndal-release.properties in
# CRYNDAL_SIGNING_DIR.
set -e

IN="$1"
OUT="$2"
if [ -z "$IN" ] || [ -z "$OUT" ]; then
  echo "usage: sign.sh <aligned.apk> <output.apk>" >&2
  exit 2
fi

DIR="${CRYNDAL_SIGNING_DIR:-$HOME/Keystores/cryndal}"

prop() {
  [ -f "$1" ] || return 0
  sed -n "s/^[[:space:]]*$2[[:space:]]*=[[:space:]]*//p" "$1" | head -1
}

PROPS="$DIR/cryndal-release.properties"
KS="${CRYNDAL_KS:-$DIR/$(prop "$PROPS" storeFile)}"
PASS="${CRYNDAL_PASS:-$(prop "$PROPS" storePassword)}"
ALIAS="${CRYNDAL_ALIAS:-$(prop "$PROPS" keyAlias)}"

[ -n "$KS" ] || KS="$DIR/cryndal-release.jks"

for f in "$KS"; do
  if [ ! -f "$f" ]; then
    echo "signing material missing: $f" >&2
    echo "point CRYNDAL_SIGNING_DIR at the key folder, or build with UNSIGNED=1" >&2
    exit 1
  fi
done
for v in PASS ALIAS; do
  if [ -z "${!v}" ]; then
    echo "signing setting missing: $v" >&2
    echo "set it in the environment or in cryndal-release.properties under $DIR" >&2
    exit 1
  fi
done

apksigner sign \
  --ks "$KS" --ks-key-alias "$ALIAS" \
  --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT" "$IN"
