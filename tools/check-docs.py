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
"""Checks the documentation against the models and against itself:

- docs/CONTRACT_RULES.md names every constraint of the three models and every
  code of DdsrDiagnostics, and none that does not exist,
- every relative link in docs/ leads to a file, and to a heading if it names one.

    tools/check-docs.py
"""

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"
RULES = DOCS / "CONTRACT_RULES.md"
OCL = "http://www.eclipse.org/fennec/m2x/ocl/1.0"
MODELS = {
    "org.eclipse.fennec.services.model/model/services.ecore",
    "org.eclipse.fennec.tags.model/model/tags.ecore",
    "org.eclipse.fennec.conditions.model/model/conditions.ecore",
}
CODES = ROOT / ("org.eclipse.fennec.services.api/src/org/eclipse/fennec/services/broker/core/"
                "DdsrDiagnostics.java")

FENCE = re.compile(r"^(```|~~~).*?^\1\s*$", re.S | re.M)
LINK = re.compile(r"\]\(([^)\s]+)\)")


def constraints():
    """Annotations of a classifier only: those of an operation or a feature are bodies, not rules."""
    names = set()
    for model in MODELS:
        for classifier in ET.parse(ROOT / model).getroot().iter("eClassifiers"):
            for annotation in classifier.findall("eAnnotations"):
                if annotation.get("source") == OCL:
                    names |= {detail.get("key") for detail in annotation.findall("details")}
    return names


def anchors(text):
    """The anchors GitHub gives the headings, and those written by hand."""
    found, seen = set(re.findall(r'<a id="([^"]+)"', text)), {}
    for heading in re.findall(r"^#{1,6}\s+(.+?)\s*$", FENCE.sub("", text), re.M):
        plain = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", heading).replace("`", "").replace("*", "")
        slug = re.sub(r"[^\w\- ]", "", plain.lower()).replace(" ", "-")
        count = seen.get(slug, 0)
        seen[slug] = count + 1
        found.add(slug if count == 0 else f"{slug}-{count}")
    return found


def rules():
    text = RULES.read_text()
    for name in sorted(constraints()):
        if f"`{name}`" not in text:
            yield f"{RULES.name} does not name the constraint {name}"
    documented = set()
    for row in re.findall(r"^\| ((?:`\w+`(?:, )?)+) \|", text, re.M):
        documented |= set(re.findall(r"`(\w+)`", row))
    for name in sorted(documented - constraints()):
        yield f"{RULES.name} names the constraint {name}, which no model has"
    codes = set(re.findall(r"int CODE_\w+\s*=\s*(\d+);", CODES.read_text()))
    listed = set(re.findall(r"^\| (\d+) \|", text.split("### The registry", 1)[1].split("###", 1)[0], re.M))
    for code in sorted(codes ^ listed, key=int):
        yield f"{RULES.name} and DdsrDiagnostics do not agree on the code {code}"


def links():
    known = {}
    for page in sorted(DOCS.glob("*.md")):
        for target in LINK.findall(FENCE.sub("", page.read_text())):
            if re.match(r"[a-z]+:", target):
                continue
            path, _, anchor = target.partition("#")
            file = (page.parent / path).resolve() if path else page
            if not file.exists():
                yield f"{page.name}: {target} leads nowhere"
            elif anchor and file.suffix == ".md":
                if file not in known:
                    known[file] = anchors(file.read_text())
                if anchor not in known[file]:
                    yield f"{page.name}: {target} names no heading"


def main():
    problems = [*rules(), *links()]
    for problem in problems:
        print(problem, file=sys.stderr)
    if not problems:
        print("the documentation names every rule and code, and its links lead somewhere")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
