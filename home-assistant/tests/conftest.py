"""A TV that answers as RemoteServer.kt, RemoteDesk.kt and RemoteHub.kt do in the app."""

import asyncio
from collections.abc import AsyncGenerator, Callable
import json
from typing import Any

from aiohttp import web
from homeassistant.core import HomeAssistant
import pytest
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.arvio import coordinator

EPISODE = {
    **{"title": "Breaking Bad", "subtitle": "S2 E5 · Breakage", "artwork": "https://image.tmdb.org/a.jpg"},
    **{"type": "tv", "id": 1396, "season": 2, "episode": 5, "live": False, "playing": True, "loading": False},
    **{"position": 60_000, "duration": 2_820_000, "speed": 1.0, "subtitleDelay": 0, "next": True, "previous": False},
    "audio": [{"label": "English", "selected": True}, {"label": "English", "selected": False}],
    "subtitles": [{"label": "Dutch", "selected": False}],
    "sources": [{"label": "1080p · Server", "selected": True}],
}
CHANNEL = {
    **{"title": "News 24", "subtitle": "Evening news", "live": True, "playing": True, "loading": False, "position": 0, "duration": 0},
    **{"speed": 1.0, "audio": [], "subtitles": [], "subtitleDelay": 0, "sources": [], "next": False, "previous": True},
}


class FakeTv:
    """What the TV knows, and what it was told."""

    def __init__(self) -> None:
        self.token = "token-1"
        self.code: str | None = "123456"
        self.device_id = "tv-1"
        self.profile = True
        self.typing = False
        self.playback: dict[str, Any] | None = None
        self.lists: dict[str, Any] = {}
        self.commands: list[dict[str, Any]] = []
        self.asked: list[tuple[str, dict[str, str]]] = []
        self.poll_seconds = 20.0
        self.port = 0
        self._runner: web.AppRunner | None = None

    async def start(self) -> None:
        app = web.Application()
        app.add_routes(
            [
                web.post("/pair", self._pair),
                web.get("/state", self._state),
                web.get("/browse/{what}", self._browse),
                web.post("/command", self._command),
            ]
        )
        self._runner = web.AppRunner(app, shutdown_timeout=1)
        await self._runner.setup()
        site = web.TCPSite(self._runner, "127.0.0.1", self.port)
        await site.start()
        self.port = self._runner.addresses[0][1]

    async def stop(self) -> None:
        if self._runner:
            runner, self._runner = self._runner, None
            # Whoever still waits for the state is hung up on, as when ARVIO closes.
            await asyncio.sleep(0.03)
            await runner.cleanup()

    def _refusal(self, request: web.Request) -> web.Response | None:
        if request.headers.get("Authorization") != f"Bearer {self.token}":
            return web.json_response({"error": "unpaired"}, status=401)
        return None

    async def _pair(self, request: web.Request) -> web.Response:
        if self.code is None or await request.text() != self.code:
            return web.json_response({"error": "wrong_code"}, status=403)
        return web.json_response({"token": self.token, "id": self.device_id, "device": "Living room"})

    def _version(self) -> str:
        # As on the TV: that the position goes on is no news.
        return str(hash(json.dumps([self.playback and {**self.playback, "position": None}, self.typing, self.profile])))

    async def _state(self, request: web.Request) -> web.Response:
        if refusal := self._refusal(request):
            return refusal
        for _ in range(int(self.poll_seconds / 0.01)):
            if self._runner is None:
                if request.transport:
                    request.transport.abort()
                break
            if self._version() != request.query.get("v"):
                break
            await asyncio.sleep(0.01)
        state = {"v": self._version(), "device": "Living room", "typing": self.typing, "profile": self.profile}
        return web.json_response({**state, "playback": self.playback})

    async def _browse(self, request: web.Request) -> web.Response:
        if refusal := self._refusal(request):
            return refusal
        if not self.profile:
            return web.json_response({"error": "no_profile"}, status=409)
        what = request.match_info["what"]
        self.asked.append((what, dict(request.query)))
        if what not in self.lists:
            return web.json_response({"error": "unavailable"}, status=404)
        return web.json_response(self.lists[what])

    async def _command(self, request: web.Request) -> web.Response:
        if refusal := self._refusal(request):
            return refusal
        command = json.loads(await request.text())
        if command["t"] in ("open", "channel") and not self.profile:
            return web.json_response({"error": "no_profile"}, status=409)
        if command["t"] == "text" and not self.typing:
            return web.json_response({"error": "no_text_field"}, status=409)
        self.commands.append(command)
        return web.json_response({"ok": True})


@pytest.fixture(autouse=True)
def _integration(enable_custom_integrations: None, socket_enabled: None, monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(coordinator, "RETRY_SECONDS", (0.01, 0.05))


@pytest.fixture
async def tv(_integration: None) -> AsyncGenerator[FakeTv]:
    fake = FakeTv()
    await fake.start()
    yield fake
    await fake.stop()


@pytest.fixture
def entry(hass: HomeAssistant, tv: FakeTv) -> MockConfigEntry:
    data = {"host": "127.0.0.1", "port": tv.port, "token": tv.token}
    mock = MockConfigEntry(domain="arvio", title="Living room", unique_id="tv-1", data=data)
    mock.add_to_hass(hass)
    return mock


@pytest.fixture
async def paired(hass: HomeAssistant, tv: FakeTv, entry: MockConfigEntry) -> MockConfigEntry:
    tv.playback = dict(EPISODE)
    assert await hass.config_entries.async_setup(entry.entry_id)
    await until(lambda: hass.states.get(PLAYER).state == "playing")
    return entry


PLAYER = "media_player.living_room"


async def until(condition: Callable[[], bool]) -> None:
    """Wait for the TV's answer, which comes outside of what Home Assistant waits for."""
    async with asyncio.timeout(5):
        while not condition():
            await asyncio.sleep(0.01)
