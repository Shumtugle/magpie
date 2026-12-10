#!/usr/bin/env python3
"""
Builds assets/catalog.json, the catalogue of lists by rubric, from a
community catalogue of news lists (MIT): its rubrics with their names in
several languages, the language their lists are written in, and the lists.

    python3 tools/catalog.py <the catalogue's own checkout>

The catalogue's core rubrics (a list per rubric, names in English only) come
first; their names in other languages are words of the application
(cat_<slug> in the word modules). Only the web's own addresses are kept,
each once in a rubric.
"""

import ast
import json
import os
import re
import sys

NAMES = ("en", "ru", "fi")


def slug(name):
    return re.sub(r"[^a-z0-9]+", "_", name.lower()).strip("_")


def clean(feeds):
    out = []
    for f in feeds:
        f = (f or "").strip()
        if re.match(r"(?i)^https?://\S+$", f) and f not in out:
            out.append(f)
    return out


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    src = sys.argv[1]
    rubrics = []
    core_path = os.path.join(src, "core_feeds.py")
    if os.path.exists(core_path):
        tree = ast.parse(open(core_path, encoding="utf-8").read())
        for node in tree.body:
            if isinstance(node, ast.Assign) and getattr(node.targets[0], "id", "") == "feeds":
                for name, feeds in ast.literal_eval(node.value).items():
                    rubrics.append({"key": "core:" + name, "word": "cat_" + slug(name), "names": {"en": name},
                                    "lang": "en", "core": True, "feeds": clean(feeds)})
    data = json.load(open(os.path.join(src, "kite_feeds.json"), encoding="utf-8"))
    for key, r in data.items():
        names = {k: v for k, v in (r.get("display_names") or {}).items() if k in NAMES and v}
        names.setdefault("en", key)
        rubrics.append({"key": key, "names": names, "lang": r.get("source_language", "en"),
                        "kind": r.get("category_type", ""), "feeds": clean(r.get("feeds", []))})
    rubrics = [r for r in rubrics if r["feeds"]]
    out = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "assets", "catalog.json")
    with open(out, "w", encoding="utf-8") as fh:
        json.dump({"rubrics": rubrics}, fh, ensure_ascii=False, separators=(",", ":"))
    print("%d rubrics, %d lists, %d bytes" % (len(rubrics), sum(len(r["feeds"]) for r in rubrics), os.path.getsize(out)))
    print("core words:", " ".join(r["word"] for r in rubrics if r.get("core")))


if __name__ == "__main__":
    main()
