"""Android resources for iOS: R.kt, and text tables and pictures for the app bundle."""
import re, shutil
import xml.etree.ElementTree as ET
from pathlib import Path

DENSITY = ["nodpi", "xxhdpi", "xhdpi", "xxxhdpi", "", "hdpi", "mdpi", "anydpi-v26"]
TYPES = ["string", "plurals", "drawable", "mipmap", "raw", "font", "color", "xml", "layout", "style", "array", "dimen", "id", "bool", "integer", "attr"]


def android_text(el):
    """The text Android makes of a string element: quotes, escapes and white space."""
    s = "".join(el.itertext())
    out, i, quoted, space = [], 0, False, False
    while i < len(s):
        c = s[i]
        if c == '"':
            quoted = not quoted
        elif c == "\\" and i + 1 < len(s):
            i += 1
            c = s[i]
            if space and out:
                out.append(" ")
            space = False
            if c == "n":
                out.append("\n")
            elif c == "t":
                out.append("\t")
            elif c == "u":
                out.append(chr(int(s[i + 1:i + 5], 16)))
                i += 4
            else:
                out.append(c)
        elif c.isspace() and c != "\u00a0" and not quoted:
            space = True
        else:
            if space and out:
                out.append(" ")
            space = False
            out.append(c)
        i += 1
    return "".join(out)


def wording(s):
    """The system, its files and its players by the name they have here."""
    return re.sub(r"Android(?![ -]?TV)", "iOS", s).replace("APK", "IPA").replace("MX Player", "Infuse")


def esc(s):
    return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")


def generate(res_dirs, assets, out, kotlin, report):
    values = {}   # language -> {"string": {name: text}, "plurals": {name: {quantity: text}}}
    colors, files = {}, {}
    names = {t: [] for t in TYPES}

    def add(t, n):
        n = n.replace(".", "_")
        if n not in names[t]:
            names[t].append(n)
        return n

    for d in res_dirs:
        if not d.exists():
            continue
        for sub in sorted(d.iterdir()):
            t, _, q = sub.name.partition("-")
            if t == "values":
                lang = q
                if re.match(r"(night|v\d+|sw|land|television|notnight)", q):
                    continue
                for f in sorted(sub.glob("*.xml")):
                    for el in ET.parse(f).getroot():
                        if el.tag in ("string", "plurals"):
                            n = el.get("name").replace(".", "_")
                            if q == "":
                                add(el.tag, n)
                            tab = values.setdefault(lang, {"string": {}, "plurals": {}})
                            if el.tag == "string":
                                tab["string"][n] = wording(android_text(el))
                            else:
                                tab["plurals"][n] = {i.get("quantity"): wording(android_text(i)) for i in el}
                        elif el.tag == "color" and q == "":
                            colors[add("color", el.get("name"))] = (el.text or "").strip()
                        elif el.tag in ("style", "dimen", "bool", "integer") and q == "":
                            add(el.tag, el.get("name"))
                        elif el.tag == "item" and el.get("type") == "id":
                            add("id", el.get("name"))
            elif t in TYPES:
                for f in sorted(sub.iterdir()):
                    n = add(t, f.name.split(".")[0])
                    rank = DENSITY.index(q) if q in DENSITY else 99
                    if rank == 99:
                        continue
                    if t == "mipmap" and f.suffix == ".xml":
                        continue
                    old = files.get((t, n))
                    if old is None or rank < old[0]:
                        files[(t, n)] = (rank, f)
                    if t == "layout":
                        for g in re.finditer(r'@\+id/(\w+)', f.read_text()):
                            add("id", g.group(1))
    add("id", "exo_content_frame")
    ids = {}
    lines = ["package com.arflix.tv", "", "/** The numbers Android's build gives to resources; the files are in the app bundle. */", "object R {"]
    for ti, t in enumerate(TYPES):
        names[t].sort()
        lines.append(f"    object {t} {{" if t != "string" else "    object string {")
        for i, n in enumerate(names[t]):
            v = 0x7F000000 | (ti + 1) << 16 | i
            ids[(t, n)] = v
            nm = f"`{n}`" if n in ("in", "is", "as", "do", "if", "try", "val", "var", "when", "object", "continue") else n
            lines.append(f"        const val {nm} = {v}")
        lines.append("    }")
    lines.append("}")
    (kotlin / "com/arflix/tv").mkdir(parents=True, exist_ok=True)
    (kotlin / "com/arflix/tv/R.kt").write_text("\n".join(lines) + "\n")

    res = out / "res"
    (res / "text").mkdir(parents=True, exist_ok=True)
    for lang, tab in values.items():
        rows = []
        for n, s in tab["string"].items():
            if ("string", n) in ids:
                rows.append(f"{ids[('string', n)] & 0xFFFF}\t{esc(s)}")
        for n, qs in tab["plurals"].items():
            if ("plurals", n) in ids:
                for q, s in qs.items():
                    rows.append(f"p{ids[('plurals', n)] & 0xFFFF}\t{q}\t{esc(s)}")
        (res / "text" / f"{lang or 'default'}.tsv").write_text("\n".join(rows) + "\n")
    table = []
    for (t, n), (_, f) in sorted(files.items()):
        if t in ("layout", "xml", "style"):
            continue
        rel = f"{t}/{f.name}"
        (res / t).mkdir(exist_ok=True)
        shutil.copyfile(f, res / rel)
        table.append(f"{ids[(t, n)]}\t{t}\t{n}\t{rel}")
    for n, v in colors.items():
        table.append(f"{ids[('color', n)]}\tcolor\t{n}\t{v}")
    for t in ("string", "plurals"):
        for n in names[t]:
            table.append(f"{ids[(t, n)]}\t{t}\t{n}\t")
    (res / "ids.tsv").write_text("\n".join(table) + "\n")
    if assets.exists():
        shutil.copytree(assets, out / "assets", dirs_exist_ok=True)
    report.append(f"resources: {len(names['string'])} texts in {len(values)} languages, {len(files)} files")
