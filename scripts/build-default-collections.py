#!/usr/bin/env python3
"""Build the collections every profile starts with from the designed pack.

Reads collections/kaptain-arvio-trimmed.json and writes web/lib/shared/default-collections.json,
which the web app imports and the Android build packs as a resource. Run it again after changing
the pack; ArvioCollectionsTest and default-collections.test.cjs check that both still match.

Two things differ from the pack: a query that a tile lists twice under different names is one row,
and "Top of the Year" covers the past twelve months instead of one fixed year.

The pack's five central rows take over the ids of the rows ARVIO shipped before, so a profile keeps
its own order and hidden rows. The other rows get ids of their own.
"""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PACK = ROOT / "collections/kaptain-arvio-trimmed.json"
OUT = ROOT / "web/lib/shared/default-collections.json"

# Pack row -> built-in group, in the order Home shows them.
CORE = [("Discover", "FEATURED"), ("Streaming Services", "SERVICE"), ("Genres", "GENRE"),
        ("Film Collections", "FRANCHISE"), ("By Decade", "DECADE")]


# TMDB has one series genre for these pairs, so the pack repeats the same query under both names.
SHARED_SERIES_GENRES = {"10759": "Action & Adventure Series", "80": "Crime & Thriller Series", "10765": "Sci-Fi & Fantasy Series"}
YEAR_AGO = "{yearAgo}"  # Filled in by the apps when they read the file.


def slug(text: str) -> str:
    text = text.lower().replace("+", "plus").replace("&", "and")
    return re.sub(r"[^a-z0-9]+", "_", text).strip("_")


def compact_source(source: dict) -> dict:
    out = {"title": source["title"], "provider": source["provider"]}
    if source["provider"] == "trakt":
        out["traktListId"] = source["traktListId"]
        return out
    kind = source["tmdbSourceType"]
    out["tmdbSourceType"] = kind
    if source.get("tmdbId") is not None:
        out["tmdbId"] = source["tmdbId"]
    if kind in ("LIST", "COLLECTION"):
        return out
    out["mediaType"] = source["mediaType"]
    if source.get("sortBy") not in (None, "", "original"):
        out["sortBy"] = source["sortBy"]
    filters = {k: v for k, v in (source.get("filters") or {}).items() if v not in (None, "")}
    if source["title"].startswith("Top of the Year"):
        filters.pop("year", None)
        filters.pop("releaseDateLte", None)
        filters["releaseDateGte"] = YEAR_AGO
    if filters:
        out["filters"] = filters
    return out


def merge_repeats(sources: list) -> list:
    """The tile's sources with each query once, at its first place."""
    seen, out = {}, []
    for source in sources:
        query = json.dumps({k: v for k, v in source.items() if k != "title"}, sort_keys=True)
        if query not in seen:
            seen[query] = source
            out.append(source)
            continue
        first = seen[query]
        genre = str((source.get("filters") or {}).get("withGenres"))
        if source.get("mediaType") == "TV" and genre in SHARED_SERIES_GENRES:
            first["title"] = SHARED_SERIES_GENRES[genre]
        elif source["title"].startswith("Anime"):
            first["title"] = source["title"]
    return out


def compact_folder(folder: dict, prefix: str) -> dict:
    out = {"id": f"collection_{prefix}_{slug(folder['title'])}"}
    for key in ("title", "tileShape", "hideTitle", "coverImageUrl", "heroBackdropUrl", "titleLogoUrl"):
        if folder.get(key) not in (None, ""):
            out[key] = folder[key]
    out["sources"] = merge_repeats([compact_source(source) for source in folder["sources"]])
    return out


def main() -> None:
    pack = json.loads(PACK.read_text(encoding="utf-8"))
    by_title = {row["title"]: row for row in pack["collections"]}
    core = dict(CORE)
    rows = [by_title[title] for title, _ in CORE] + [row for row in pack["collections"] if row["title"] not in core]
    collections = []
    for row in rows:
        group = core.get(row["title"])
        key = group.lower() if group else f"kaptain_{slug(row['title'])}"
        out = {"id": f"collection_rail_{key}", "packCollectionId": row["id"], "title": row["title"],
               "group": group or "NETWORK"}
        if not group:
            out["railKey"] = key
        out["folders"] = [compact_folder(folder, key) for folder in row["folders"]]
        collections.append(out)
    ids = [row["id"] for row in collections] + [f["id"] for row in collections for f in row["folders"]]
    assert len(ids) == len(set(ids)), "duplicate ids"
    head = {key: pack[key] for key in ("attribution", "source")}
    # One folder per line keeps the file small and its diffs readable.
    lines = ["{" + json.dumps(head, ensure_ascii=False)[1:-1] + ',"collections":[']
    for i, row in enumerate(collections):
        meta = {k: v for k, v in row.items() if k != "folders"}
        lines.append(json.dumps(meta, ensure_ascii=False, separators=(",", ":"))[:-1] + ',"folders":[')
        lines.append(",\n".join(json.dumps(f, ensure_ascii=False, separators=(",", ":")) for f in row["folders"]))
        lines.append("]}" + ("," if i < len(collections) - 1 else ""))
    lines.append("]}")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
