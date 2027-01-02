from ipaddress import ip_address

from homeassistant.config_entries import SOURCE_USER, SOURCE_ZEROCONF
from homeassistant.core import HomeAssistant
from homeassistant.helpers.service_info.zeroconf import ZeroconfServiceInfo
from pytest_homeassistant_custom_component.common import MockConfigEntry

from .conftest import FakeTv, until


def announced(port: int, device: str | None = "tv-1") -> ZeroconfServiceInfo:
    return ZeroconfServiceInfo(
        ip_address=ip_address("127.0.0.1"),
        ip_addresses=[ip_address("127.0.0.1")],
        port=port,
        hostname="tv.local.",
        type="_arvio-remote._tcp.local.",
        name="Living room._arvio-remote._tcp.local.",
        properties={"id": device} if device else {},
    )


async def test_a_tv_on_the_network_is_paired_with_its_code(hass: HomeAssistant, tv: FakeTv) -> None:
    flow = await hass.config_entries.flow.async_init("arvio", context={"source": SOURCE_ZEROCONF}, data=announced(tv.port))
    assert flow["step_id"] == "pair"
    assert flow["description_placeholders"] == {"name": "Living room"}

    wrong = await hass.config_entries.flow.async_configure(flow["flow_id"], {"code": "000000"})
    assert wrong["errors"] == {"base": "wrong_code"}

    done = await hass.config_entries.flow.async_configure(flow["flow_id"], {"code": "123 456"})
    assert done["title"] == "Living room"
    assert done["data"] == {"host": "127.0.0.1", "port": tv.port, "token": "token-1"}
    assert done["result"].unique_id == "tv-1"


async def test_a_tv_can_be_added_by_address(hass: HomeAssistant, tv: FakeTv) -> None:
    flow = await hass.config_entries.flow.async_init("arvio", context={"source": SOURCE_USER})
    address = {"host": " 127.0.0.1 ", "port": tv.port, "code": "123456"}
    await tv.stop()
    unreachable = await hass.config_entries.flow.async_configure(flow["flow_id"], address)
    assert unreachable["errors"] == {"base": "cannot_connect"}
    await tv.start()
    done = await hass.config_entries.flow.async_configure(flow["flow_id"], address)
    assert done["data"] == {"host": "127.0.0.1", "port": tv.port, "token": "token-1"}


async def test_what_is_typed_as_an_address_cannot_crash_the_form(hass: HomeAssistant) -> None:
    for host in ("http://tv", "tv:8120", "not a host", "tv/#token"):
        flow = await hass.config_entries.flow.async_init("arvio", context={"source": SOURCE_USER})
        answer = await hass.config_entries.flow.async_configure(flow["flow_id"], {"host": host, "port": 1, "code": "123456"})
        assert answer["errors"] == {"base": "cannot_connect"}, host


async def test_a_known_tv_is_followed_to_its_new_address(hass: HomeAssistant, entry: MockConfigEntry) -> None:
    answer = await hass.config_entries.flow.async_init("arvio", context={"source": SOURCE_ZEROCONF}, data=announced(9999))
    assert answer["reason"] == "already_configured"
    assert entry.data["port"] == 9999
    assert entry.data["token"] == "token-1"


async def test_something_else_with_that_name_is_ignored(hass: HomeAssistant) -> None:
    answer = await hass.config_entries.flow.async_init("arvio", context={"source": SOURCE_ZEROCONF}, data=announced(1, None))
    assert answer["reason"] == "not_arvio"


async def test_a_tv_that_unpaired_everything_asks_for_its_new_code(hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry) -> None:
    tv.token = "token-2"
    tv.typing = True
    await until(lambda: bool(hass.config_entries.flow.async_progress()))
    assert hass.states.get("media_player.living_room").state == "off"
    flow = hass.config_entries.flow.async_progress()[0]

    tv.device_id = "tv-2"
    other = await hass.config_entries.flow.async_configure(flow["flow_id"], {"code": "123456"})
    assert other["reason"] == "another_tv"
    assert paired.data["token"] == "token-1"

    tv.device_id = "tv-1"
    # It asks again by itself.
    await until(lambda: bool(hass.config_entries.flow.async_progress()))
    again = hass.config_entries.flow.async_progress()[0]
    done = await hass.config_entries.flow.async_configure(again["flow_id"], {"code": "123456"})
    assert done["reason"] == "reauth_successful"
    assert paired.data["token"] == "token-2"
    await until(lambda: hass.states.get("media_player.living_room").state == "playing")


async def test_it_still_asks_for_the_new_code_after_another_dialog_was_open(
    hass: HomeAssistant, tv: FakeTv, paired: MockConfigEntry
) -> None:
    dialog = await paired.start_reconfigure_flow(hass)
    tv.token = "token-2"
    tv.typing = True
    await until(lambda: hass.states.get("media_player.living_room").state == "off")
    hass.config_entries.flow.async_abort(dialog["flow_id"])
    await until(lambda: [flow["context"]["source"] for flow in hass.config_entries.flow.async_progress()] == ["reauth"])


async def test_the_address_can_be_changed(hass: HomeAssistant, tv: FakeTv, entry: MockConfigEntry) -> None:
    hass.config_entries.async_update_entry(entry, data={**entry.data, "port": 1})
    flow = await entry.start_reconfigure_flow(hass)
    done = await hass.config_entries.flow.async_configure(flow["flow_id"], {"host": "127.0.0.1", "port": tv.port, "code": "123456"})
    assert done["reason"] == "reconfigure_successful"
    assert entry.data["port"] == tv.port
