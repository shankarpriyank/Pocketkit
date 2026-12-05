"""Generates the tool registry from the private local copy of jellykit.site.

Run:  python3 -I tools/registry/generate.py [path-to-jellykit-local]
      (defaults to ~/Projects/jellykit-local; reads files only, makes no network requests)

Writes:
  core/registry/src/commonMain/kotlin/app/pocketkit/registry/GeneratedTools.kt
  tools/registry/registry.json

Sources, all inside the local copy:
  readable/chunks/1df2bk56bfhqj.js   the site's tool registry (evaluated by jsreg.py): id, name,
                                     description, category, alsoIn, impl, preset, accepts,
                                     priority, featured, quick, keywords, and the POPULAR list
  readable/tool-chunk-map.json       cross-checked only; see IMPL below
  site/tools/<id>/index.html         SEO title and FAQ phrasing, used as extra search keywords
  site/<category>/index.html         the "N tools" count on each category page, cross-checked
And, in this folder:
  curation.txt                       our groups and short descriptions, one line per tool

IMPL: a tool's implementation is the registry's `impl ?? id`, exactly as the site's own
`implOf()` computes it. tool-chunk-map.json agrees for 445 tools; for the 102 tools built by
factory helpers (`er("camel-case", ...)`, `an(...)`, ...) its regex could not see the helper's
`impl:` and fell back to the tool id, so it lists 261 implementations where the site has 161.

PRIORITY: the site sorts by priority descending (default 0, range 0..100). ToolInfo wants lower =
more important with a default of 100, so we emit `100 - sitePriority` (site default 0 -> 100).
"""
import html
import json
import os
import re
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import jsreg  # noqa: E402

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
LOCAL = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.expanduser("~/Projects/jellykit-local")
REGISTRY_CHUNK = os.path.join(LOCAL, "readable/chunks/1df2bk56bfhqj.js")
CHUNK_MAP = os.path.join(LOCAL, "readable/tool-chunk-map.json")
SITE = os.path.join(LOCAL, "site")
OUT_KT = os.path.join(ROOT, "core/registry/src/commonMain/kotlin/app/pocketkit/registry/GeneratedTools.kt")
OUT_JSON = os.path.join(HERE, "registry.json")
CURATION = os.path.join(HERE, "curation.txt")

CATEGORY_ENUM = {
    "images": "Images", "pdf": "Pdf", "developer": "Developer", "text": "Text", "data": "Data",
    "media": "Media", "utilities": "Utilities", "design": "Design", "security": "Security",
    "files": "Files", "social": "Social", "business": "Business",
}
# What the site's category pages say (tools whose category or alsoIn names the category).
SITE_COUNTS = {
    "developer": 134, "images": 99, "pdf": 61, "text": 68, "data": 38, "media": 41,
    "utilities": 91, "design": 45, "security": 36, "files": 17, "social": 33, "business": 32,
}
IMAGES_GROUPS = {"Edit", "Convert", "Effects", "Inspect"}  # plus at most one more

# Row subtitles from the approved design, matched by tool name.
DESIGN_LINES = {
    "Image Compressor": "Make photos smaller",
    "Merge PDF": "Join PDFs into one",
    "JSON Formatter": "Tidy and check JSON",
    "QR Code Generator": "Text or link to QR",
    "Case Converter": "UPPER, lower, Title and more",
    "Photo Editor": "Crop, rotate, adjust, draw",
    "Image Converter": "JPG, PNG, WebP, HEIC",
    "Image Resizer": "Exact size or percentage",
    "Image Cropper": "Free or fixed ratio",
    "Remove Metadata": "Strip location and camera data",
    "Blur & Redact": "Hide faces and text",
    "Image Filters": "Looks and effects",
    "Compress PDF": "Smaller PDFs for email",
    "Split PDF": "Pull out pages or cut it into parts",
    "PDF to Images": "Each page as a JPG or PNG",
    "File Inspector": "Type, size and what's inside",
    "ZIP Creator": "Pack files into a .zip",
    "File Hash / Checksum": "SHA-256 to check a download",
    "Trim Video": "Keep just the moment you want",
    "Compress Video": "Lower the size, keep the length",
    "Screenshot Studio": "Frames and backgrounds",
    "Images to PDF": "One PDF, a photo per page",
    "Image Combiner": "Side by side or stacked",
    "Word Counter": "Words, characters, reading time",
    "Password Generator": "Strong passwords in a tap",
    "Unit Converter": "Length, weight, temperature…",
    "Video to GIF": "Turn a clip into a GIF",
}
DESCRIPTION_AIM, DESCRIPTION_MAX = 32, 36  # the design's own Split PDF line is 35

# Extra words people search with, on top of the site's keywords and SEO phrasing.
SHRINK = ["smaller", "reduce", "shrink", "reduce size", "make smaller", "file size"]
INTENT = {
    "image-compress": SHRINK + ["shrink a photo", "shrink photo", "shrink image", "make a photo smaller",
                                "reduce photo size", "compress photo", "compress picture"],
    "image-optimizer": SHRINK + ["optimize for web", "lighter images"],
    "batch-compress": SHRINK + ["compress many photos", "shrink photos"],
    "pdf-compress": SHRINK + ["shrink a pdf", "smaller pdf", "reduce pdf size", "pdf for email"],
    "video-compress": SHRINK + ["shrink a video", "smaller video", "reduce video size"],
    "zip-create": SHRINK + ["compress files", "compress a folder", "zip files", "zip a folder", "make a zip"],
    "svg-optimizer": ["smaller", "reduce", "shrink"],
    "json-minifier": ["smaller", "reduce", "shrink"],
    "css-minifier": ["smaller", "reduce", "shrink"],
    "html-minifier": ["smaller", "reduce", "shrink"],
    "sql-minifier": ["smaller", "shrink"],
    "remove-metadata": ["remove location from photo", "remove location", "remove gps", "photo location",
                        "hide location", "strip exif", "photo privacy"],
    "exif-remover": ["remove location from photo", "remove gps", "strip exif", "photo privacy"],
    "pdf-remove-metadata": ["remove author from pdf", "pdf privacy"],
    "pdf-merge": ["join two pdfs", "join pdfs", "combine pdfs", "combine two pdfs", "put pdfs together"],
    "pdf-split": ["separate pdf pages", "cut a pdf", "split pdf pages"],
    "pdf-to-images": ["pdf to jpg", "pdf to png", "pdf pages as images"],
    "images-to-pdf": ["jpg to pdf", "photos to pdf", "pictures to pdf", "scan to pdf"],
    "pdf-unlock": ["remove pdf password", "open locked pdf"],
    "pdf-protect": ["password protect pdf", "lock a pdf"],
    "zip-tool": ["unzip", "open a zip", "extract zip", "extract files"],
    "zip-browser": ["unzip", "open a zip", "peek inside zip"],
    "image-resize": ["resize photo", "resize picture", "change photo size", "scale image"],
    "image-crop": ["crop photo", "crop picture", "cut photo"],
    "image-convert": ["heic to jpg", "change image format", "photo format"],
    "image-combine": ["join photos", "combine photos", "photos side by side", "collage"],
    "image-redact": ["blur face", "hide face", "blur text", "censor", "hide personal info"],
    "image-filters": ["photo filter", "vintage look"],
    "photo-editor": ["edit photo", "edit picture", "draw on photo"],
    "screenshot-studio": ["beautify screenshot", "screenshot background", "screenshot frame"],
    "file-hash": ["verify a download", "check a download", "file checksum", "sha256 of a file"],
    "file-inspector": ["what is this file", "file type", "file info"],
    "video-trim": ["cut video", "shorten video", "clip a video"],
    "video-to-gif": ["make a gif", "gif from video", "clip to gif"],
    "audio-trimmer": ["cut mp3", "trim mp3", "ringtone maker"],
    "word-counter": ["count words", "how many words", "essay length"],
    "password-generator": ["new password", "random password", "secure password"],
    "unit-converter": ["convert units", "metric to imperial", "km to miles", "kg to lbs", "celsius to fahrenheit"],
    "qr-generator": ["make a qr code", "qr code for a link", "qr for url"],
    "case-converter": ["change case", "capitalize", "uppercase", "lowercase"],
    "json-formatter": ["pretty print json", "beautify json", "format json", "json validator"],
    "remove-background": ["transparent background", "transparent png"],
}
# Image tools also answer to everyday words.
PHOTO_WORDS = ["photo", "picture"]



# The site opens these four CSV tools on the same view; on a phone each should start on its own step.
# Keys are the csv-studio engine's option keys.
PRESET_ADDITIONS = {
    "csv-duplicates": {"op": "dedupe"},
    "csv-split-column": {"op": "split"},
    "csv-merge-columns": {"op": "merge"},
}

def fail(msg):
    sys.exit(f"generate.py: {msg}")


# ---------------------------------------------------------------------------------------------
# Read the site

def read_registry():
    src = open(REGISTRY_CHUNK, encoding="utf-8").read()
    chunk = jsreg.Chunk(src)
    tools = chunk.module_with("oP = [").env.lookup("oP")
    pop_mod = chunk.module_with('"POPULAR"')
    m = re.search(r'"POPULAR",\s*0,\s*\[', pop_mod.body)
    start = pop_mod.start + m.end() - 1
    end = jsreg.matching(src, start, "[", "]")
    popular = jsreg.evaluate(jsreg.Parser(jsreg.tokenize(src, start, end)).expr(), pop_mod.env)
    return tools, popular


def plain(v):
    """Drops opaque values (icons, components) and normalises JS undefined to None."""
    if isinstance(v, jsreg.Ref):
        return None
    if isinstance(v, dict):
        return {k: plain(x) for k, x in v.items() if not isinstance(x, jsreg.Ref)}
    if isinstance(v, list):
        return [plain(x) for x in v]
    return v


def read_seo_phrases(tool_id, name):
    """The tool page's custom SEO title and FAQ phrasing, when the site wrote them (46 tools)."""
    path = os.path.join(SITE, "tools", tool_id, "index.html")
    if not os.path.exists(path):
        fail(f"missing page {path}")
    s = open(path, encoding="utf-8").read()
    out = []
    title = html.unescape(re.search(r"<title>(.*?)</title>", s).group(1)).split(" | ")[0]
    if title.lower() != name.lower():
        for part in title.split(": "):
            for inner in re.findall(r"\(([^)]*)\)", part):
                out.append(inner)
            part = re.sub(r"\([^)]*\)", "", part)
            part = re.sub(r"\b(Online|Free)\b", "", part)
            part = re.sub(r"\s+", " ", part).strip()
            out.extend(part.split(", "))  # "JPG, PNG, WebP" is a list of words, not a phrase
    q = re.search(r'"FAQPage","mainEntity":\[\{"@type":"Question","name":"(.*?)"', s)
    if q:
        ask = re.match(r"How do I (.*) for free\?$", html.unescape(json.loads(f'"{q.group(1)}"')))
        if ask and ask.group(1) != f"use {name}":
            out.append(ask.group(1))
    return [p.lower() for p in out if p and p.lower() != name.lower()]


def read_category_counts():
    counts = {}
    for cat in CATEGORY_ENUM:
        s = open(os.path.join(SITE, cat, "index.html"), encoding="utf-8").read()
        m = re.search(r">(\d+)<!-- --> tools<|>(\d+) tools<", s)
        counts[cat] = int(m.group(1) or m.group(2)) if m else None
    return counts


def read_curation():
    rows = {}
    for n, line in enumerate(open(CURATION, encoding="utf-8"), 1):
        line = line.rstrip("\n")
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        parts = [p.strip() for p in line.split("|")]
        if len(parts) != 3:
            fail(f"curation.txt:{n}: expected 'id | group | description'")
        tid, group, desc = parts
        if tid in rows:
            fail(f"curation.txt:{n}: {tid} listed twice")
        rows[tid] = (group, desc)
    return rows


# ---------------------------------------------------------------------------------------------
# Build

def dedupe(words):
    seen, out = set(), []
    for w in words:
        w = w.strip()
        if w and w.lower() not in seen:
            seen.add(w.lower())
            out.append(w)
    return out


def build():
    raw, popular = read_registry()
    raw = [plain(t) for t in raw]
    chunk_map = json.load(open(CHUNK_MAP, encoding="utf-8"))["tools"]
    curation = read_curation()

    ids = [t["id"] for t in raw]
    if len(ids) != 547 or len(set(ids)) != 547:
        fail(f"expected 547 unique tools, got {len(ids)} ({len(set(ids))} unique)")
    if set(ids) != set(chunk_map):
        fail("registry ids differ from tool-chunk-map.json ids")
    missing = [i for i in ids if i not in curation]
    extra = [i for i in curation if i not in set(ids)]
    if missing or extra:
        fail(f"curation.txt is out of date. Missing: {missing}. Unknown: {extra}")

    names = {t["name"] for t in raw}
    unknown_design = [n for n in DESIGN_LINES if n not in names]
    if unknown_design:
        fail(f"design lines for unknown tools: {unknown_design}")

    tools, problems, long_lines = [], [], []
    for t in raw:
        tid, name = t["id"], t["name"]
        group, curated = curation[tid]
        category = t["category"]
        if category not in CATEGORY_ENUM:
            fail(f"{tid}: unknown category {category}")
        also = [c for c in (t.get("alsoIn") or []) if c != category]
        for c in also:
            if c not in CATEGORY_ENUM:
                fail(f"{tid}: unknown alsoIn category {c}")
        if len(set(also)) != len(also):
            fail(f"{tid}: duplicate alsoIn")

        site_desc = t["description"]
        description = DESIGN_LINES.get(name) or curated or site_desc
        if DESIGN_LINES.get(name) and curated:
            fail(f"{tid}: has a design line, leave its curation.txt description empty")
        if not description or "\n" in description or description.endswith("."):
            problems.append(f"{tid}: bad description {description!r}")
        if len(description) > DESCRIPTION_MAX:
            problems.append(f"{tid}: description longer than {DESCRIPTION_MAX}: {description!r} "
                            "(write a shorter one in curation.txt)")
        elif len(description) > DESCRIPTION_AIM:
            long_lines.append(f"{tid}: {description!r} ({len(description)})")

        impl = t.get("impl") or tid
        preset = dict(t.get("preset") or {})
        # Pocketkit's own additions where the site's presets don't tell tools apart.
        preset.update(PRESET_ADDITIONS.get(tid, {}))
        for k, v in preset.items():
            if not isinstance(v, (str, bool, int, float)):
                fail(f"{tid}: preset {k} has unsupported value {v!r}")

        site_priority = t.get("priority") or 0
        if not 0 <= site_priority <= 100:
            fail(f"{tid}: site priority {site_priority} outside 0..100")

        keywords = list(t.get("keywords") or [])
        keywords += read_seo_phrases(tid, name)
        keywords += INTENT.get(tid, [])
        if category == "images" and "image" in (t.get("accepts") or []):
            keywords += PHOTO_WORDS
        keywords = dedupe(keywords)

        tools.append({
            "id": tid,
            "name": name,
            "description": description,
            "siteDescription": site_desc,
            "category": category,
            "alsoIn": also,
            "group": group,
            "impl": impl,
            "chunkMapImpl": chunk_map[tid]["impl"],
            "preset": preset,
            "accepts": list(t.get("accepts") or []),
            "priority": 100 - site_priority,
            "sitePriority": site_priority,
            "multiPriority": t.get("multiPriority"),
            "featured": bool(t.get("featured")),
            "quick": bool(t.get("quick")),
            "multiple": bool(t.get("multiple")),
            "action": t.get("action"),
            "related": t.get("related") or [],
            "popularRank": popular.index(tid) if tid in popular else None,
            "keywords": keywords,
        })
    if problems:
        fail("\n  " + "\n  ".join(problems))

    # Category counts, as the site's category pages show them.
    page_counts = read_category_counts()
    for cat, expected in SITE_COUNTS.items():
        n = sum(1 for t in tools if t["category"] == cat or cat in t["alsoIn"])
        if n != expected or page_counts[cat] not in (None, expected):
            fail(f"{cat}: {n} tools incl. alsoIn, brief says {expected}, page says {page_counts[cat]}")

    # Groups: 3 to 6 per category; Images uses the design's four plus at most one more.
    by_cat = {}
    for t in tools:
        by_cat.setdefault(t["category"], set()).add(t["group"])
    for cat, groups in by_cat.items():
        if not 3 <= len(groups) <= 6:
            fail(f"{cat}: {len(groups)} groups {sorted(groups)}")
    img = by_cat["images"]
    if not IMAGES_GROUPS <= img or len(img - IMAGES_GROUPS) > 1:
        fail(f"images groups {sorted(img)}")

    # Implementations: the registry's impl, cross-checked against tool-chunk-map.json.
    factory = [t for t in tools if t["impl"] != t["chunkMapImpl"]]
    for t in factory:
        if t["chunkMapImpl"] != t["id"]:
            fail(f"{t['id']}: impl {t['impl']} vs chunk map {t['chunkMapImpl']}")
    return tools, popular, factory, long_lines


# ---------------------------------------------------------------------------------------------
# Write

def kstr(s):
    return '"' + (s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$")
                  .replace("\n", "\\n").replace("\t", "\\t")) + '"'


def kvalue(v):
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, int):
        return f"{v}L"
    if isinstance(v, float):
        return repr(v) if not v.is_integer() else f"{v:.1f}"
    return kstr(v)


def klist(items, indent):
    one = "listOf(" + ", ".join(items) + ")"
    if len(one) + indent <= 116:
        return one
    pad = " " * (indent + 4)
    lines, cur = [], ""
    for it in items:
        piece = it + ","
        if cur and len(pad) + len(cur) + 1 + len(piece) > 116:
            lines.append(pad + cur)
            cur = piece
        else:
            cur = f"{cur} {piece}" if cur else piece
    if cur:
        lines.append(pad + cur)
    return "listOf(\n" + "\n".join(lines) + "\n" + " " * indent + ")"


def kotlin_entry(t):
    i = " " * 8
    out = [
        "    ToolInfo(",
        f"{i}id = {kstr(t['id'])},",
        f"{i}name = {kstr(t['name'])},",
        f"{i}description = {kstr(t['description'])},",
        f"{i}category = Category.{CATEGORY_ENUM[t['category']]},",
    ]
    if t["alsoIn"]:
        out.append(f"{i}alsoIn = listOf({', '.join('Category.' + CATEGORY_ENUM[c] for c in t['alsoIn'])}),")
    out.append(f"{i}impl = {kstr(t['impl'])},")
    if t["preset"]:
        pairs = ", ".join(f"{kstr(k)} to {kvalue(v)}" for k, v in t["preset"].items())
        out.append(f"{i}preset = Preset(mapOf({pairs})),")
    if t["accepts"]:
        out.append(f"{i}accepts = {klist([kstr(a) for a in t['accepts']], 8)},")
    if t["priority"] != 100:
        out.append(f"{i}priority = {t['priority']},")
    if t["featured"]:
        out.append(f"{i}featured = true,")
    if t["quick"]:
        out.append(f"{i}quick = true,")
    out.append(f"{i}keywords = {klist([kstr(k) for k in t['keywords']], 8)},")
    out.append(f"{i}group = {kstr(t['group'])},")
    out.append("    ),")
    return "\n".join(out)


def write_kotlin(tools):
    per = 40
    parts = [tools[k:k + per] for k in range(0, len(tools), per)]
    out = [
        "// Generated by tools/registry/generate.py from the local copy of the site's registry",
        "// and tools/registry/curation.txt. Do not edit by hand: change those and run",
        "// `python3 -I tools/registry/generate.py`.",
        "package app.pocketkit.registry",
        "",
        "import app.pocketkit.engine.Preset",
        "",
        f"/** All {len(tools)} tools in the site's order. Split into parts so no method gets too large for the JVM. */",
        "internal fun generatedTools(): List<ToolInfo> =",
        "    " + " +\n        ".join(f"toolsPart{n}()" for n in range(len(parts))),
        "",
    ]
    for n, part in enumerate(parts):
        out.append(f"private fun toolsPart{n}(): List<ToolInfo> = listOf(")
        out.extend(kotlin_entry(t) for t in part)
        out.append(")")
        out.append("")
    os.makedirs(os.path.dirname(OUT_KT), exist_ok=True)
    with open(OUT_KT, "w", encoding="utf-8") as f:
        f.write("\n".join(out))
    return len(parts)


def write_json(tools, popular):
    doc = {
        "note": ("Generated by tools/registry/generate.py. Private: derived from the local copy of "
                 "jellykit.site, which has no license. Fields match ToolInfo; extras: siteDescription, "
                 "sitePriority (site sorts it descending; priority = 100 - sitePriority), multiPriority, "
                 "multiple, action, related, popularRank (index in the site's POPULAR list), and "
                 "chunkMapImpl (what readable/tool-chunk-map.json says; wrong for factory-built tools)."),
        "count": len(tools),
        "popular": popular,
        "tools": [{k: v for k, v in t.items() if v is not None} for t in tools],
    }
    with open(OUT_JSON, "w", encoding="utf-8") as f:
        json.dump(doc, f, ensure_ascii=False, indent=1)
        f.write("\n")


def main():
    tools, popular, factory, long_lines = build()
    parts = write_kotlin(tools)
    write_json(tools, popular)

    def count(pred):
        return {c: sum(1 for t in tools if pred(t, c)) for c in CATEGORY_ENUM}

    print(f"{len(tools)} tools, {len({t['impl'] for t in tools})} implementations, "
          f"written in {parts} parts to {os.path.relpath(OUT_KT, ROOT)} and {os.path.relpath(OUT_JSON, ROOT)}")
    print("primary:", count(lambda t, c: t["category"] == c))
    print("with alsoIn:", count(lambda t, c: t["category"] == c or c in t["alsoIn"]))
    print(f"{len(factory)} factory-built tools whose impl differs from tool-chunk-map.json "
          f"(it fell back to the id): {sorted({t['impl'] for t in factory})}")
    accepts = {}
    for t in tools:
        for a in t["accepts"]:
            accepts[a] = accepts.get(a, 0) + 1
    print("accepts:", dict(sorted(accepts.items(), key=lambda kv: -kv[1])))
    for cat in CATEGORY_ENUM:
        groups = {}
        for t in tools:
            if t["category"] == cat:
                groups[t["group"]] = groups.get(t["group"], 0) + 1
        print(f"groups {cat}: {groups}")
    if long_lines:
        print(f"{len(long_lines)} descriptions over {DESCRIPTION_AIM} characters:")
        for line in long_lines:
            print("  " + line)


if __name__ == "__main__":
    main()
