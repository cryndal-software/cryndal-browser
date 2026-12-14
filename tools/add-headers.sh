#!/bin/bash
# Copyright © 2026 Cryndal Software
#
# This Source Code Form is subject to the terms of the Mozilla Public License,
# v. 2.0. If a copy of the MPL was not distributed with this file, You can
# obtain one at https://mozilla.org/MPL/2.0/.
#
# The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL licences
# under its Secondary Licences terms. Distributed as is, without warranty.
# Cryndal Software, the Cryndal name and the Cryndal logo are trademarks of
# Cryndal Software.

# Prepend the Cryndal Software MPL-2.0 header to source files.
set -u
cd "$(git rev-parse --show-toplevel)" || exit 1

YEAR=2026
HOLDER="Copyright © $YEAR Cryndal Software"

read -r -d '' BLOCK <<EOF
/*
 * $HOLDER
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */
EOF

XMLHDR='<!--
  '"$HOLDER"'
  This Source Code Form is subject to the terms of the Mozilla Public License,
  v. 2.0. If a copy of the MPL was not distributed with this file, You can
  obtain one at https://mozilla.org/MPL/2.0/.

  The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL licences
  under its Secondary Licences terms. Distributed as is, without warranty.
  Cryndal Software, the Cryndal name and the Cryndal logo are trademarks of
  Cryndal Software.
-->'

HASHHDR="# $HOLDER
#
# This Source Code Form is subject to the terms of the Mozilla Public License,
# v. 2.0. If a copy of the MPL was not distributed with this file, You can
# obtain one at https://mozilla.org/MPL/2.0/.
#
# The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL licences
# under its Secondary Licences terms. Distributed as is, without warranty.
# Cryndal Software, the Cryndal name and the Cryndal logo are trademarks of
# Cryndal Software."

count=0
added=0

prepend() {
  local f="$1" hdr="$2" after_decl="$3"
  grep -q "Mozilla Public" "$f" && return 1
  if [ "$after_decl" = yes ] && head -1 "$f" | grep -q '^<?xml'; then
    head -1 "$f" > "$f.tmp"
    printf '%s\n\n' "$hdr" >> "$f.tmp"
    tail -n +2 "$f" >> "$f.tmp"
  else
    printf '%s\n\n' "$hdr" > "$f.tmp"
    cat "$f" >> "$f.tmp"
  fi
  mv "$f.tmp" "$f"
  return 0
}

while IFS= read -r f; do
  case "$f" in
    gradlew|gradle/wrapper/*) continue ;;
  esac
  count=$((count+1))
  case "$f" in
    *.kt|*.kts|*.java|*.js|*.pro)
      prepend "$f" "$BLOCK" no && added=$((added+1)) ;;
    *.xml)
      prepend "$f" "$XMLHDR" yes && added=$((added+1)) ;;
    *.html)
      grep -q '^<!DOCTYPE' "$f" && { doc=yes; } || doc=no
      if [ "$doc" = yes ]; then
        head -1 "$f" > "$f.tmp"
        printf '%s\n\n' "$XMLHDR" >> "$f.tmp"
        tail -n +2 "$f" >> "$f.tmp"
        mv "$f.tmp" "$f"
        added=$((added+1))
      else
        prepend "$f" "$XMLHDR" yes && added=$((added+1))
      fi ;;
    *.sh|*.yml|*.toml|*.properties)
      prepend "$f" "$HASHHDR" no && added=$((added+1)) ;;
  esac
done < <(git ls-files)

echo "scanned=$count headers_added=$added"
