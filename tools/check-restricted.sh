#!/usr/bin/env bash
#
# Copyright (c) 2026 Contributors to the Eclipse Foundation.
#
# This program and the accompanying materials are made
# available under the terms of the Eclipse Public License 2.0
# which is available at https://www.eclipse.org/legal/epl-2.0/
#
# SPDX-License-Identifier: EPL-2.0
#
# Compares the "restricted" artifacts of DEPENDENCIES with the known ones in
# restricted-dependencies.txt. Fails for a new one, and when there is no list
# to compare. A known one that is approved by now is only pointed out.
#
# Usage: tools/check-restricted.sh [DEPENDENCIES]
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPENDENCIES="${1:-$HERE/../DEPENDENCIES}"
if [ ! -s "$DEPENDENCIES" ]; then
  echo "::error::$DEPENDENCIES is missing or empty: the licence tool gave no answer"
  exit 1
fi
# Without the version: a review is asked for once, and a snapshot moves.
FOUND=$(awk -F', *' '$3 == "restricted" { print $1 }' "$DEPENDENCIES" | sed 's|^[^/]*/[^/]*/||; s|/[^/]*$||' | sort -u)
KNOWN=$(sed 's/#.*//; s/[[:space:]]*$//; /^$/d' "$HERE/restricted-dependencies.txt" | sort -u)

GONE=$(comm -13 <(printf '%s\n' "$FOUND") <(printf '%s\n' "$KNOWN"))
[ -z "$GONE" ] || printf 'no longer restricted, take it off the list: %s\n' $GONE

NEW=$(comm -23 <(printf '%s\n' "$FOUND") <(printf '%s\n' "$KNOWN"))
if [ -n "$NEW" ]; then
  printf '::error::restricted and not known: %s\n' $NEW
  exit 1
fi
echo "every restricted dependency is a known one"
