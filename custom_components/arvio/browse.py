"""What ARVIO can play, as Home Assistant's media browser, search and voice assistants see it.

Ids: a movie or series is its TMDB number, a season `1396/2`, an episode `1396/2/5`, and a channel
the id ARVIO gives it.
"""

import asyncio
from collections.abc import Coroutine
from typing import Any

from homeassistant.components.media_player import (
    BrowseError,
    BrowseMedia,
    MediaClass,
    MediaType,
    SearchMedia,
    SearchMediaQuery,
)
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError

from .const import DOMAIN
from .coordinator import ArvioCoordinator

FOLDER = "arvio"
ROW = "row/"
SEARCHABLE = [MediaClass.MOVIE, MediaClass.TV_SHOW, MediaClass.CHANNEL]
# What ARVIO can search for.
MIN_QUERY, MAX_QUERY = 2, 100


def open_command(media_type: str, media_id: str) -> dict[str, Any]:
    """Return the command that plays this."""
    try:
        if media_type == MediaType.CHANNEL:
            return {"kind": "channel", "id": media_id}
        if media_type == MediaType.MOVIE:
            return {"kind": "open", "type": "movie", "id": int(media_id), "play": True}
        if media_type == MediaType.TVSHOW:
            return {"kind": "open", "type": "tv", "id": int(media_id), "play": True}
        if media_type == MediaType.EPISODE:
            show, season, episode = map(int, media_id.split("/"))
            return {"kind": "open", "type": "tv", "id": show, "season": season, "episode": episode, "play": True}
    except ValueError:
        pass
    raise ServiceValidationError(
        translation_domain=DOMAIN,
        translation_key="not_playable",
        translation_placeholders={"type": media_type, "id": media_id},
    )


async def browse(coordinator: ArvioCoordinator, media_type: str | None, media_id: str | None) -> BrowseMedia:
    """Return one page of the media browser."""
    if not media_id:
        return await _home(coordinator)
    if media_type == MediaType.TVSHOW:
        return await _seasons(coordinator, media_id)
    if media_type == MediaType.SEASON and "/" in media_id:
        show, season = media_id.split("/", 1)
        found = await coordinator.browse("episodes", id=show, season=season)
        return _folder(f"Season {season}", media_id, _episodes(show, found), MediaClass.SEASON, MediaType.SEASON)
    if media_type == FOLDER:
        if media_id == "channels":
            return _folder("Live TV", media_id, await _channels(coordinator, ""))
        for title, key, items in _rows(await coordinator.browse("home")):
            if media_id == key:
                return _folder(title, media_id, _titles(items))
    raise BrowseError(f"ARVIO does not have {media_type} {media_id}")


async def search(coordinator: ArvioCoordinator, query: SearchMediaQuery) -> SearchMedia:
    """Search titles and channels; voice assistants play the first result."""
    text = query.search_query.strip()[:MAX_QUERY]
    if len(text) < MIN_QUERY:
        return SearchMedia(result=[])
    wanted = set(query.media_filter_classes or SEARCHABLE)
    asked = []
    if wanted & {MediaClass.MOVIE, MediaClass.TV_SHOW}:
        asked.append(_search_titles(coordinator, text, wanted))
    if MediaClass.CHANNEL in wanted:
        asked.append(_channels(coordinator, text))
    answers = await asyncio.gather(*(_tried(search) for search in asked))
    found = [item for answer in answers if isinstance(answer, list) for item in answer]
    # Films come from the internet and channels from the TV's own list: one can fail without the other.
    for answer in answers:
        if isinstance(answer, HomeAssistantError) and not found:
            raise answer
    # Who says the whole name of a channel does not mean a film that contains it.
    named = [item for item in found if item.media_class == MediaClass.CHANNEL and item.title.casefold() == text.casefold()]
    return SearchMedia(result=[*named, *(item for item in found if item not in named)])


async def _tried(search: Coroutine[Any, Any, list[BrowseMedia]]) -> list[BrowseMedia] | HomeAssistantError:
    try:
        return await search
    except HomeAssistantError as err:
        return err


async def _search_titles(coordinator: ArvioCoordinator, text: str, wanted: set[MediaClass]) -> list[BrowseMedia]:
    found = await coordinator.browse("search", q=text)
    return [item for item in _titles(found["items"]) if item.media_class in wanted]


async def _home(coordinator: ArvioCoordinator) -> BrowseMedia:
    rows = _rows(await coordinator.browse("home"))
    children = [_link(title, key, items[0].get("image")) for title, key, items in rows if items]
    page = _folder("ARVIO", "", [*children, _link("Live TV", "channels")])
    page.can_search = True
    page.search_media_classes = SEARCHABLE
    return page


def _rows(home: dict[str, Any]) -> list[tuple[str, str, list[dict[str, Any]]]]:
    return [
        ("Continue watching", "watching", home["watching"]),
        ("Watchlist", "saved", home["saved"]),
        *((row["title"], ROW + row["title"], row["items"]) for row in home["rows"]),
    ]


async def _seasons(coordinator: ArvioCoordinator, show: str) -> BrowseMedia:
    found = await coordinator.browse("episodes", id=show, season=1)
    seasons = found.get("seasons") or 1
    children = _episodes(show, found)
    if seasons > 1:
        children = [
            BrowseMedia(
                media_class=MediaClass.SEASON,
                media_content_type=MediaType.SEASON,
                media_content_id=f"{show}/{season}",
                title=f"Season {season}",
                can_play=False,
                can_expand=True,
            )
            for season in range(1, seasons + 1)
        ]
    return _folder("Episodes", show, children, MediaClass.TV_SHOW, MediaType.TVSHOW)


async def _channels(coordinator: ArvioCoordinator, query: str) -> list[BrowseMedia]:
    found = await coordinator.browse("channels", q=query)
    return [_playable(MediaClass.CHANNEL, MediaType.CHANNEL, item["id"], item["name"], item.get("logo")) for item in found["channels"]]


def _titles(items: list[dict[str, Any]]) -> list[BrowseMedia]:
    return [_title(item) for item in items]


def _title(item: dict[str, Any]) -> BrowseMedia:
    image = item.get("image") or item.get("backdrop")
    if item["type"] == "movie":
        return _playable(MediaClass.MOVIE, MediaType.MOVIE, str(item["id"]), item["title"], image)
    season, episode = item.get("season"), item.get("episode")
    if season is not None and episode is not None:
        name = f"{item['title']} · S{season} E{episode}"
        return _playable(MediaClass.EPISODE, MediaType.EPISODE, f"{item['id']}/{season}/{episode}", name, image)
    show = _playable(MediaClass.TV_SHOW, MediaType.TVSHOW, str(item["id"]), item["title"], image)
    show.can_expand = True
    return show


def _episodes(show: str, found: dict[str, Any]) -> list[BrowseMedia]:
    return [
        _playable(
            MediaClass.EPISODE,
            MediaType.EPISODE,
            f"{show}/{item['season']}/{item['episode']}",
            f"{item['episode']}. {item['title']}",
            item.get("image"),
        )
        for item in found["episodes"]
    ]


def _playable(media_class: MediaClass, media_type: MediaType, media_id: str, title: str, image: str | None) -> BrowseMedia:
    return BrowseMedia(
        media_class=media_class,
        media_content_type=media_type,
        media_content_id=media_id,
        title=title,
        can_play=True,
        can_expand=False,
        thumbnail=image,
    )


def _folder(
    title: str,
    media_id: str,
    children: list[BrowseMedia],
    media_class: MediaClass = MediaClass.DIRECTORY,
    media_type: str = FOLDER,
) -> BrowseMedia:
    return BrowseMedia(
        media_class=media_class,
        media_content_type=media_type,
        media_content_id=media_id,
        title=title,
        can_play=False,
        can_expand=True,
        children=children,
    )


def _link(title: str, media_id: str, image: str | None = None) -> BrowseMedia:
    folder = _folder(title, media_id, [])
    folder.thumbnail = image
    return folder
