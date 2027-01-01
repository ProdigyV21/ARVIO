from datetime import timedelta
from typing import Any

from homeassistant.components.media_player import MediaPlayerEntityFeature as Feature
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers.event import async_track_state_change_event
from homeassistant.util import dt as dt_util
import pytest
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_fire_time_changed

from custom_components.arvio.api import ArvioError

from .conftest import CHANNEL, EPISODE, PLAYER, FakeTv, until


async def call(hass: HomeAssistant, service: str, entity: str = PLAYER, **data: Any) -> None:
    domain, name = service.split(".")
    await hass.services.async_call(domain, name, {"entity_id": entity, **data}, blocking=True)


def state(hass: HomeAssistant, entity: str = PLAYER) -> str:
    return hass.states.get(entity).state


async def test_an_episode(hass: HomeAssistant, paired: MockConfigEntry) -> None:
    shown = hass.states.get(PLAYER).attributes
    assert shown["media_content_type"] == "tvshow"
    assert (shown["media_series_title"], shown["media_title"]) == ("Breaking Bad", "Breakage")
    assert (shown["media_season"], shown["media_episode"]) == ("2", "5")
    assert (shown["media_position"], shown["media_duration"]) == (60, 2820)
    assert shown["supported_features"] & Feature.NEXT_TRACK
    assert not shown["supported_features"] & Feature.PREVIOUS_TRACK


async def test_a_channel_has_no_pause_and_steps_through_channels(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    tv.playback = dict(CHANNEL)
    await until(lambda: hass.states.get(PLAYER).attributes.get("media_channel") == "News 24")
    shown = hass.states.get(PLAYER).attributes
    assert shown["media_content_type"] == "channel"
    assert shown["media_title"] == "Evening news"
    assert "media_duration" not in shown
    assert not shown["supported_features"] & (Feature.PAUSE | Feature.SEEK)
    assert state(hass, "number.living_room_speed") == "unavailable"
    assert state(hass, "select.living_room_audio") == "unavailable"
    await call(hass, "media_player.media_next_track")
    await call(hass, "media_player.media_previous_track")
    assert tv.commands == [{"t": "channelstep", "by": 1}, {"t": "channelstep", "by": -1}]


async def test_a_tv_that_is_off_is_no_error(
    hass: HomeAssistant, tv: FakeTv, entry: MockConfigEntry, caplog: pytest.LogCaptureFixture
) -> None:
    await tv.stop()
    assert await hass.config_entries.async_setup(entry.entry_id)
    assert state(hass) == "off"
    assert state(hass, "remote.living_room_remote") == "unavailable"
    await tv.start()
    await until(lambda: state(hass) == "idle")
    await tv.stop()
    await until(lambda: state(hass) == "off")
    with pytest.raises(HomeAssistantError, match="Open it on the TV first"):
        await call(hass, "media_player.play_media", media_content_type="movie", media_content_id="603")
    assert not [record for record in caplog.records if record.levelname in ("WARNING", "ERROR") and "arvio" in record.name]
    # Back in the state it had before.
    await tv.start()
    await until(lambda: state(hass) == "idle")


async def test_one_lost_answer_is_not_off(
    hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry, monkeypatch: pytest.MonkeyPatch
) -> None:
    client = paired.runtime_data.client
    answers = client.state
    lost: list[str] = []

    async def lossy(version: str) -> dict[str, Any]:
        if not lost:
            lost.append(version)
            raise ArvioError("lost")
        return await answers(version)

    seen: list[str] = []
    async_track_state_change_event(hass, PLAYER, lambda event: seen.append(event.data["new_state"].state))
    monkeypatch.setattr(client, "state", lossy)
    for title in ("Better Call Saul", "El Camino"):
        tv.playback = {**EPISODE, "title": title}
        await until(lambda title=title: hass.states.get(PLAYER).attributes["media_series_title"] == title)
    assert lost
    assert set(seen) == {"playing"}


async def test_a_film_that_loads_is_not_paused_and_can_be(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    tv.playback = {**EPISODE, "title": "Better Call Saul", "playing": False, "loading": True}
    await until(lambda: hass.states.get(PLAYER).attributes["media_series_title"] == "Better Call Saul")
    assert state(hass) == "playing"
    assert state(hass, "sensor.living_room_ends_at") != "unknown"
    await call(hass, "media_player.media_pause")
    await call(hass, "media_player.media_play")
    assert [command["k"] for command in tv.commands] == ["pause", "play"]


async def test_the_position_keeps_up_with_the_speed(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    tv.poll_seconds = 0.03
    tv.playback = {**EPISODE, "speed": 1.5}
    await until(lambda: float(state(hass, "number.living_room_speed")) == 1.5)
    tv.playback["position"] = 1_860_000
    await until(lambda: hass.states.get(PLAYER).attributes["media_position"] == 1860)


async def test_a_live_stream_of_an_add_on_is_no_film(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    tv.playback = {**EPISODE, "live": True, "duration": 0}
    await until(lambda: hass.states.get(PLAYER).attributes["media_content_type"] == "video")


async def test_the_other_buttons(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    await call(hass, "media_player.media_seek", seek_position=1200.5)
    await call(hass, "media_player.volume_up")
    await call(hass, "media_player.media_next_track")
    await call(hass, "media_player.media_stop")
    assert tv.commands == [{"t": "seek", "ms": 1_200_500}, {"t": "key", "k": "volumeup"}, {"t": "key", "k": "next"}, {"t": "home"}]


@pytest.mark.parametrize(
    ("media_type", "media_id", "command"),
    [
        ("movie", "603", {"t": "open", "type": "movie", "id": 603, "play": True}),
        ("tvshow", "1396", {"t": "open", "type": "tv", "id": 1396, "play": True}),
        ("episode", "1396/2/5", {"t": "open", "type": "tv", "id": 1396, "season": 2, "episode": 5, "play": True}),
        ("channel", "m3u:bbc/1", {"t": "channel", "id": "m3u:bbc/1"}),
    ],
)
async def test_play(
    hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry, media_type: str, media_id: str, command: dict[str, Any]
) -> None:
    await call(hass, "media_player.play_media", media_content_type=media_type, media_content_id=media_id)
    assert tv.commands == [command]


@pytest.mark.parametrize(("media_type", "media_id"), [("movie", "Dune"), ("episode", "1396/2"), ("music", "https://example.com/a.mp3")])
async def test_what_arvio_cannot_play(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry, media_type: str, media_id: str) -> None:
    with pytest.raises(ServiceValidationError):
        await call(hass, "media_player.play_media", media_content_type=media_type, media_content_id=media_id)
    assert not tv.commands


async def test_nothing_opens_before_a_profile_is_chosen(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    tv.playback, tv.profile = None, False
    await until(lambda: state(hass) == "on")
    with pytest.raises(HomeAssistantError, match="Choose a profile"):
        await call(hass, "media_player.play_media", media_content_type="movie", media_content_id="603")
    tv.profile = True
    await until(lambda: state(hass) == "idle")


async def test_tracks(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    audio = hass.states.get("select.living_room_audio")
    assert audio.state == "English"
    assert audio.attributes["options"] == ["English", "English (2)"]
    assert state(hass, "select.living_room_subtitles") == "off"
    await call(hass, "select.select_option", "select.living_room_audio", option="English (2)")
    await call(hass, "select.select_option", "select.living_room_subtitles", option="Dutch")
    await call(hass, "select.select_option", "select.living_room_subtitles", option="off")
    assert tv.commands == [
        {"t": "audio", "i": 1, "label": "English"},
        {"t": "subtitle", "i": 0, "label": "Dutch"},
        {"t": "subtitle", "i": -1, "label": ""},
    ]


async def test_numbers(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    assert state(hass, "number.living_room_sleep_timer") == "0"
    await call(hass, "number.set_value", "number.living_room_sleep_timer", value=45)
    await call(hass, "number.set_value", "number.living_room_subtitle_timing", value=-1.5)
    await call(hass, "number.set_value", "number.living_room_speed", value=1.25)
    assert tv.commands == [{"t": "sleep", "min": 45}, {"t": "subtitledelay", "ms": -1500}, {"t": "speed", "v": 1.25}]

    tv.playback = {**EPISODE, "sleepLeft": 45 * 60_000}
    await until(lambda: state(hass, "number.living_room_sleep_timer") == "45")
    paired.runtime_data.received -= timedelta(minutes=10)
    async_fire_time_changed(hass, dt_util.utcnow() + timedelta(minutes=1, seconds=1))
    await until(lambda: state(hass, "number.living_room_sleep_timer") == "35")


async def test_the_end_moves_only_when_something_happened(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    sensor = "sensor.living_room_ends_at"
    end = state(hass, sensor)
    left = dt_util.parse_datetime(end) - dt_util.utcnow()
    assert left.total_seconds() == pytest.approx(2760, abs=5)
    tv.playback = {**EPISODE, "position": 61_000, "title": "Other"}
    await until(lambda: hass.states.get(PLAYER).attributes["media_series_title"] == "Other")
    assert state(hass, sensor) == end
    tv.playback = {**EPISODE, "playing": False}
    await until(lambda: state(hass, sensor) == "unknown")


async def test_the_remote(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    remote = "remote.living_room_remote"
    await call(hass, "remote.send_command", remote, command=["down", "ok"], num_repeats=2, delay_secs=0)
    assert [command["k"] for command in tv.commands] == ["down", "ok", "down", "ok"]
    with pytest.raises(HomeAssistantError, match="text field"):
        await call(hass, "remote.send_command", remote, command="text:Dune")
    tv.commands.clear()
    with pytest.raises(ServiceValidationError, match="power is not a key"):
        await call(hass, "remote.send_command", remote, command=["home", "power"])
    with pytest.raises(ServiceValidationError, match="cannot switch the TV"):
        await call(hass, "remote.turn_off", remote)
    assert not tv.commands


async def test_it_can_be_removed(hass: HomeAssistant, paired: MockConfigEntry) -> None:
    assert await hass.config_entries.async_remove(paired.entry_id)
    await hass.async_block_till_done()
    assert hass.states.get(PLAYER) is None
