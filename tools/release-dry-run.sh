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
# Contributors:
#     Data In Motion - initial API and implementation
#
# Releases this checkout into a directory instead of Maven Central, then looks
# at what would have been published (tools/check-release.py): versions, poms,
# sources, javadoc, and every dependency that is not on Central.
#
#   tools/release-dry-run.sh [<directory>]   default: a new directory below build/
#
# Nothing is signed and nothing is sent. The copy bnd keeps of every release goes
# into the same directory and not into ~/.m2, where it would hide the real one.
set -euo pipefail
cd "$(dirname "$0")/.."
out="${1:-build/release-dry-run/$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$out/remote" "$out/local"
out="$(cd "$out" && pwd)"
if [ -n "$(ls -A "$out/remote")" ]; then
  echo "$out/remote is not empty: bnd would skip what is there" >&2
  exit 2
fi
target=cnf/ext/zz-dry-run.bnd
trap 'rm -f "$target" cnf/ext/zz-dry-run.mvn' EXIT
: > cnf/ext/zz-dry-run.mvn
cat > "$target" <<BND
-plugin.zz.DryRun: aQute.bnd.repository.maven.provider.MavenBndRepository;releaseUrl="file:$out/remote/";snapshotUrl="file:$out/remote/";local="$out/local";index=\${.}/zz-dry-run.mvn;name=DryRun
-releaserepo: DryRun
BND
# The passphrase must not reach the build: a dry run signs nothing.
env -u GPG_PASSPHRASE DO_RELEASE=true ./gradlew --no-daemon --continue release --rerun-tasks
python3 tools/check-release.py "$out/remote"
