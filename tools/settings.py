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
"""Writes docs/SETTINGS.md: every setting of every component, from the metatype
the built bundles carry — so the page says what the code says.

    ./gradlew jar && tools/settings.py          writes the page
    ./gradlew jar && tools/settings.py --check  fails when the page is out of date
"""

import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PAGE = ROOT / "docs" / "SETTINGS.md"

# Not for a deployment: examples, demos, and what a test configures.
LEFT_OUT = re.compile(r"\.(examples|demo|itest|m2t|tests|tck)(\.|$)")

# The order of the page; a bundle in no group fails the run, so that a new one is placed.
GROUPS = [
    ("A node of Remote Service Admin", "One of these two is usually all a node needs; "
     "they derive the settings of the parts below ([Remote Service Admin](RSA.md)).", ["rsa.config"]),
    ("The client", "", ["client.java", "client.rest", "client.messaging"]),
    ("Serving a contract from its document", "One factory configuration per contract "
     "([Transports](TRANSPORTS.md)).", ["provider.rest", "provider.messaging"]),
    ("Security", "What each mode needs is in [Security](SECURITY.md).",
     ["security.oauth", "security.jwt", "security.mtls"]),
    ("Conditions and tags", "[Conditions](CONDITIONS.md), [Tags](TAGS.md).",
     ["conditions.client", "conditions.service", "conditions.ddsr", "tags.service", "tags.ddsr"]),
    ("The broker", "The container image fills these from environment variables, which are listed in "
     "[Deployment](DEPLOYMENT.md).", ["broker.core", "broker.mqtt", "models.atlas", "models.atlas.local"]),
    ("The parts of Remote Service Admin", "Derived from the role. State them only on a node wired by hand.",
     ["rsa", "rsa.topology", "rsa.distribution.rest", "rsa.distribution.messaging", "rsa.discovery.rest",
      "rsa.discovery.mqtt"]),
]


def short(bundle):
    return bundle.removeprefix("org.eclipse.fennec.").removeprefix("services.")


def cell(text):
    text = re.sub(r"\s+", " ", text or "").strip()
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("|", "\\|") \
        .replace("{{", "{ {").replace("*", "\\*")


def code(text):
    return "`" + text.replace("|", "\\|") + "`" if text else ""


def tag(element):
    return element.tag.rsplit("}", 1)[-1]


def component_pids(jar):
    """Implementation class -> configuration PIDs, from the component descriptions."""
    pids = {}
    for name in jar.namelist():
        if re.fullmatch(r"OSGI-INF/[^/]+\.xml", name):
            component = ET.fromstring(jar.read(name))
            for child in component:
                if tag(child) == "implementation":
                    pids[child.get("class")] = component.get("configuration-pid", component.get("name")).split()
    return pids


def settings():
    """Bundle -> [(pid, is a factory, name, description, [attribute])]"""
    found = {}
    for path in sorted(ROOT.glob("org.eclipse.fennec.*/generated/org.eclipse.fennec.*.jar")):
        bundle = path.stem
        if path.parent.parent.name != bundle or LEFT_OUT.search(bundle) \
                or not (path.parent.parent / "bnd.bnd").exists():
            continue
        with zipfile.ZipFile(path) as jar:
            pids = component_pids(jar)
            for name in sorted(jar.namelist()):
                if not re.fullmatch(r"OSGI-INF/metatype/[^/]+\.xml", name):
                    continue
                root = ET.fromstring(jar.read(name))
                for ocd in (e for e in root if tag(e) == "OCD"):
                    designates = [e for e in root if tag(e) == "Designate"
                                  and any(o.get("ocdref") == ocd.get("id") for o in e)]
                    named = [(d.get("factoryPid") or d.get("pid"), bool(d.get("factoryPid"))) for d in designates]
                    if not named:
                        named = [(p, False) for p in pids.get(ocd.get("id").split("$")[0], [])]
                    if not named:
                        sys.exit(f"{bundle}: no PID for {ocd.get('id')}")
                    found.setdefault(bundle, []).append((named, ocd.get("name") or "", ocd.get("description") or "",
                                                         [a for a in ocd if tag(a) == "AD"]))
    return found


def rows(attributes):
    for a in sorted(attributes, key=lambda a: a.get("id").lstrip(".")):
        kind = a.get("type") + ("[]" if a.get("cardinality", "0") not in ("0", "1") else "")
        default = a.get("default")
        needed = a.get("required", "true") == "true" and not default
        options = [o.get("value") for o in a if tag(o) == "Option"]
        about = cell(a.get("description")) or cell(a.get("name"))
        if options:
            about += " One of " + ", ".join(code(o) for o in options) + "."
        yield f"| {code(a.get('id'))} | {kind} | {'**required**' if needed else code(default)} | {about} |"


def page():
    found = settings()
    placed = {b for _, _, bundles in GROUPS for b in bundles}
    unplaced = sorted(short(b) for b in found if short(b) not in placed)
    if unplaced:
        sys.exit("in no group of tools/settings.py: " + ", ".join(unplaced))
    absent = sorted(placed - {short(b) for b in found})
    if absent:
        sys.exit("no built bundle with settings (run ./gradlew jar first): " + ", ".join(absent))
    out = ["# Settings", "",
           "Every setting of every component, with its default. This page is generated from the",
           "metatype in the bundles (`tools/settings.py`); change the annotation in the code,",
           "not this page.", "",
           "A setting is a property of a configuration in Configuration Admin, under the PID",
           "above its table. **Factory** means one configuration per instance: `<pid>~<name>`",
           "in a configurator document. The RSA roles take a name in the same way when a",
           "framework holds several nodes. A setting that begins with a dot is a secret:",
           "Declarative Services keeps it out of the service properties, and the name without",
           "the dot is not read.", "",
           "An empty default means that the setting is optional and off. Some belong",
           "together: with an `issuer`, `jwks.uri` and `audiences` are needed as well, and a",
           "contract is read from either `model.bundle` with `model.entry` or `model.url`.",
           "A component refuses what does not fit together with a message that says so."]
    by_name = {short(b): entries for b, entries in found.items()}
    for title, about, bundles in GROUPS:
        out += ["", f"## {title}"]
        if about:
            out += ["", about]
        for bundle in bundles:
            for named, name, description, attributes in by_name[bundle]:
                pids = ", ".join(f"`{pid}`" + (" (factory)" if factory else "") for pid, factory in dict(named).items())
                out += ["", f"### {cell(name) or bundle}", "",
                        f"{pids} — bundle `{next(b for b in found if short(b) == bundle)}`"]
                if description:
                    out += ["", cell(description)]
                if attributes:
                    out += ["", "| Setting | Type | Default | What it does |", "| --- | --- | --- | --- |"]
                    out += rows(attributes)
    return "\n".join(out) + "\n"


def main():
    text = page()
    if "--check" in sys.argv[1:]:
        if not PAGE.exists() or PAGE.read_text(encoding="utf-8") != text:
            sys.exit("docs/SETTINGS.md is not what the bundles say — run tools/settings.py and commit it")
        print("docs/SETTINGS.md is up to date")
        return
    PAGE.write_text(text, encoding="utf-8")
    print(f"wrote {PAGE.relative_to(ROOT)}: {text.count(chr(10) + '### ')} components")


if __name__ == "__main__":
    main()
