import asyncio
from datetime import timedelta
from pathlib import Path

from homeassistant.components.automation import async_get_blueprints
from homeassistant.components.blueprint.models import Blueprint
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.exceptions import HomeAssistantError
from homeassistant.setup import async_setup_component
from homeassistant.util import dt as dt_util
from homeassistant.util import yaml as yaml_util
import pytest
from pytest_homeassistant_custom_component.common import async_fire_time_changed, async_mock_service

FILE = Path(__file__).parents[1] / "blueprints" / "movie_lights.yaml"
PLAYER = "media_player.arvio"


async def test_lights_dim_for_a_film_and_come_back(hass: HomeAssistant, monkeypatch: pytest.MonkeyPatch) -> None:
    def player(state: str, kind: str | None = "tvshow") -> None:
        hass.states.async_set(PLAYER, state, {"media_content_type": kind} if kind else {})

    async def settle() -> None:
        # async_block_till_done would wait for the automation, which runs as long as the film.
        await asyncio.sleep(0.05)

    async def later(seconds: int) -> None:
        async_fire_time_changed(hass, dt_util.utcnow() + timedelta(seconds=seconds))
        await settle()

    player("idle", None)
    hass.states.async_set("light.lamp", "on", {"brightness": 200})
    hass.states.async_set("light.bed", "on", {"brightness": 90})
    hass.states.async_set("light.hall", "on", {"brightness": 150})
    hass.states.async_set("light.night", "on", {"brightness": 12})
    hass.states.async_set("light.dark", "off")
    # Every lamp fails: none may keep the others from being put back.
    calls = async_mock_service(hass, "light", "turn_on", raise_exception=HomeAssistantError("no power"))
    blueprint = Blueprint(
        yaml_util.load_yaml_dict(FILE), expected_domain="automation", path="arvio.yaml", schema=async_get_blueprints(hass)._blueprint_schema
    )
    monkeypatch.setattr(async_get_blueprints(hass), "_load_blueprint", lambda path: blueprint)
    use = {
        "path": "arvio.yaml",
        "input": {"player": PLAYER, "lights": ["light.lamp", "light.bed", "light.hall", "light.night", "light.dark"]},
    }
    assert await async_setup_component(hass, "automation", {"automation": {"alias": "Movie", "use_blueprint": use}})
    await hass.async_block_till_done()

    player("playing", "channel")
    await settle()
    assert not calls

    player("playing")
    await settle()
    assert [(sorted(call.data["entity_id"]), call.data["brightness_pct"]) for call in calls] == [
        (["light.bed", "light.hall", "light.lamp"], 10)
    ]

    # The next episode.
    player("idle", None)
    await settle()
    player("playing")
    await later(6)
    assert len(calls) == 1

    hass.states.async_set("light.bed", "off")
    player("paused")
    await settle()
    await later(6)
    assert sorted((call.data["entity_id"], call.data["brightness"]) for call in calls[1:]) == [(["light.hall"], 150), (["light.lamp"], 200)]

    # The film goes on while the lamps are being put back.
    player("playing")
    await settle()
    seen: list[str] = []

    async def turn_on(call: ServiceCall) -> None:
        seen.append("dim" if "brightness_pct" in call.data else "back")
        if seen == ["back"]:
            player("playing")
            await settle()

    hass.services.async_register("light", "turn_on", turn_on)
    player("paused")
    await settle()
    await later(6)
    await settle()
    assert seen == ["back", "back", "dim"]
