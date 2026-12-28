#!/usr/bin/env python3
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
"""Looks at a release in a directory the way Central and a user will.

    tools/check-release.py <directory>    exit code 1 when something is wrong

Asks Maven Central for each dependency; everything else is read from the files.
"""

import collections
import concurrent.futures
import re
import sys
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

POM = "{http://maven.apache.org/POM/4.0.0}"
CENTRAL = "https://repo1.maven.org/maven2"


def pages(jar):
    with zipfile.ZipFile(jar) as archive:
        return [n for n in archive.namelist() if not n.endswith("/")]


def on_central(dependency):
    group, artifact, version = dependency
    url = f"{CENTRAL}/{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.pom"
    try:
        urllib.request.urlopen(urllib.request.Request(url, method="HEAD"), timeout=30).close()
        return None
    except urllib.error.HTTPError as answer:
        return "not on Central" if answer.code == 404 else f"Central answered {answer.code}"
    except OSError as failure:
        return f"not asked: {failure}"


def main():
    root = Path(sys.argv[1])
    wrong, own, needed = [], set(), collections.defaultdict(set)
    for file in sorted(root.rglob("*.pom")):
        pom = ET.parse(file).getroot()
        name, version = pom.findtext(POM + "artifactId"), pom.findtext(POM + "version")
        own.add((pom.findtext(POM + "groupId"), name, version))
        if "SNAPSHOT" in version or not re.fullmatch(r"\d+\.\d+\.\d+", version):
            wrong.append(f"{name}: version {version}")
        for element in ("name", "description", "url", "licenses", "developers", "scm"):
            found = pom.find(POM + element)
            if found is None or not (len(found) or (found.text or "").strip()):
                wrong.append(f"{name}: no <{element}> in the pom")
        for dependency in pom.iter(POM + "dependency"):
            needed[tuple(dependency.findtext(POM + k) for k in ("groupId", "artifactId", "version"))].add(name)
        jars = {kind: file.with_name(f"{file.stem}{kind}.jar") for kind in ("", "-sources", "-javadoc")}
        missing = [str(jar.name) for jar in jars.values() if not jar.exists()]
        if missing:
            wrong.append(f"{name}: missing {', '.join(missing)}")
            continue
        if any(n.endswith(".class") and n != "module-info.class" for n in pages(jars[""])):
            if not any(n.endswith(".html") for n in pages(jars["-javadoc"])):
                wrong.append(f"{name}: javadoc without a page")
            if not any(n.endswith(".java") for n in pages(jars["-sources"])):
                wrong.append(f"{name}: sources without a file")
    if not own:
        sys.exit(f"no release in {root}")
    foreign = sorted(d for d in needed if d not in own)
    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        for dependency, problem in zip(foreign, pool.map(on_central, foreign)):
            if problem:
                wrong.append(f"{':'.join(map(str, dependency))}: {problem}, needed by {', '.join(sorted(needed[dependency]))}")
    print(f"{len(own)} bundles, {len(foreign)} dependencies from elsewhere")
    for line in wrong:
        print("  " + line)
    sys.exit(1 if wrong else 0)


if __name__ == "__main__":
    main()
