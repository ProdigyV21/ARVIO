from typing import Any

from homeassistant.core import HomeAssistant
from homeassistant.helpers import intent
from homeassistant.setup import async_setup_component
import pytest
from pytest_homeassistant_custom_component.common import MockConfigEntry
from pytest_homeassistant_custom_component.typing import WebSocketGenerator

from .conftest import PLAYER, FakeTv

DUNE = {"type": "movie", "id": 438631, "title": "Dune", "year": "2021", "image": "https://image.tmdb.org/dune.jpg"}
SHOW = {"type": "tv", "id": 1396, "title": "Breaking Bad", "backdrop": "https://image.tmdb.org/bb.jpg"}
CHANNELS = [{"id": "c1", "name": "Dune Channel"}, {"id": "c2", "name": "News 24", "logo": "https://logo/n.png"}]


@pytest.fixture(autouse=True)
def _lists(tv: FakeTv) -> None:
    tv.lists = {
        "home": {"watching": [{**SHOW, "season": 2, "episode": 5}], "saved": [], "rows": [{"title": "Trending", "items": [DUNE, SHOW]}]},
        "search": {"items": [DUNE, SHOW]},
        "channels": {"channels": CHANNELS},
        "episodes": {"seasons": 2, "episodes": [{"season": 1, "episode": 1, "title": "Pilot", "watched": False}]},
    }


@pytest.fixture
async def ask(hass: HomeAssistant, hass_ws_client: WebSocketGenerator, paired: MockConfigEntry) -> Any:
    client = await hass_ws_client(hass)

    async def send(kind: str, **fields: Any) -> dict[str, Any]:
        await client.send_json_auto_id({"type": f"media_player/{kind}", "entity_id": PLAYER, **fields})
        return await client.receive_json()

    return send


def brief(page: dict[str, Any]) -> list[tuple[str, str, str]]:
    return [(child["media_content_type"], child["media_content_id"], child["title"]) for child in page["result"]["children"]]


async def test_every_page_leads_to_the_next(ask: Any, tv: FakeTv) -> None:
    root = await ask("browse_media")
    assert brief(root) == [
        ("arvio", "watching", "Continue watching"),
        ("arvio", "row/Trending", "Trending"),
        ("arvio", "channels", "Live TV"),
    ]
    watching = await ask("browse_media", media_content_type="arvio", media_content_id="watching")
    assert brief(watching) == [("episode", "1396/2/5", "Breaking Bad · S2 E5")]
    assert watching["result"]["children"][0]["thumbnail"] == SHOW["backdrop"]
    row = await ask("browse_media", media_content_type="arvio", media_content_id="row/Trending")
    assert brief(row) == [("movie", "438631", "Dune"), ("tvshow", "1396", "Breaking Bad")]
    seasons = await ask("browse_media", media_content_type="tvshow", media_content_id="1396")
    assert brief(seasons) == [("season", "1396/1", "Season 1"), ("season", "1396/2", "Season 2")]
    season = await ask("browse_media", media_content_type="season", media_content_id="1396/1")
    assert brief(season) == [("episode", "1396/1/1", "1. Pilot")]
    assert tv.asked[-1] == ("episodes", {"id": "1396", "season": "1"})
    live = await ask("browse_media", media_content_type="arvio", media_content_id="channels")
    assert brief(live) == [("channel", "c1", "Dune Channel"), ("channel", "c2", "News 24")]


async def test_a_series_with_one_season_opens_its_episodes(ask: Any, tv: FakeTv) -> None:
    tv.lists["episodes"]["seasons"] = 1
    assert brief(await ask("browse_media", media_content_type="tvshow", media_content_id="1396")) == [("episode", "1396/1/1", "1. Pilot")]


async def test_a_page_that_is_gone(ask: Any) -> None:
    assert not (await ask("browse_media", media_content_type="arvio", media_content_id="row/Gone"))["success"]


async def test_search(ask: Any, tv: FakeTv) -> None:
    async def found(query: str, **fields: Any) -> list[str]:
        return [item["title"] for item in (await ask("search_media", search_query=query, **fields))["result"]["result"]]

    assert await found("dune") == ["Dune", "Breaking Bad", "Dune Channel", "News 24"]
    assert await found("news 24") == ["News 24", "Dune", "Breaking Bad", "Dune Channel"]
    assert await found("dune", media_filter_classes=["tv_show"]) == ["Breaking Bad"]
    assert await found("dune", media_filter_classes=["album"]) == []
    assert await found("d") == []
    titles = tv.lists.pop("search")
    assert await found("news 24") == ["News 24", "Dune Channel"]
    del tv.lists["channels"]
    assert not (await ask("search_media", search_query="dune"))["success"]
    tv.lists["search"] = titles
    assert await found("dune") == ["Dune", "Breaking Bad"]


async def test_play_dune_by_voice(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    assert await async_setup_component(hass, "intent", {})
    await hass.async_block_till_done()
    await intent.async_handle(hass, "test", "HassMediaSearchAndPlay", {"search_query": {"value": "Dune"}, "name": {"value": "Living room"}})
    assert tv.commands == [{"t": "open", "type": "movie", "id": 438631, "play": True}]
