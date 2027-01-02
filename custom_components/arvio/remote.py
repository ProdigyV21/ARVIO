"""The keys of the TV's own remote, and typing."""

import asyncio
from collections.abc import Iterable
from typing import Any

from homeassistant.components.remote import ATTR_DELAY_SECS, ATTR_NUM_REPEATS, DEFAULT_DELAY_SECS, RemoteEntity
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import ServiceValidationError
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .const import DOMAIN
from .coordinator import ArvioConfigEntry
from .entity import ArvioEntity

PARALLEL_UPDATES = 0

TEXT = "text:"
COMMANDS: dict[str, dict[str, Any]] = {
    **{
        key: {"kind": "key", "k": key}
        for key in (
            *("up", "down", "left", "right", "ok", "back"),
            *("play", "pause", "playpause", "rewind", "forward", "next", "previous"),
            *("channelup", "channeldown", "volumeup", "volumedown", "mute"),
            *"0123456789",
        )
    },
    "home": {"kind": "home"},
    "lastchannel": {"kind": "lastchannel"},
}


async def async_setup_entry(hass: HomeAssistant, entry: ArvioConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    """Add the remote of one TV."""
    async_add_entities([ArvioRemote(entry.runtime_data, "remote")])


class ArvioRemote(ArvioEntity, RemoteEntity):
    """Presses keys in ARVIO. It cannot reach anything else on the TV, nor switch it on."""

    _attr_translation_key = "remote"

    @property
    def is_on(self) -> bool:
        """Whether ARVIO is there to press keys in."""
        return self.available

    async def async_turn_on(self, **kwargs: Any) -> None:
        """Say that this takes another integration."""
        self._cannot_switch()

    async def async_turn_off(self, **kwargs: Any) -> None:
        """Say that this takes another integration."""
        self._cannot_switch()

    def _cannot_switch(self) -> None:
        raise ServiceValidationError(translation_domain=DOMAIN, translation_key="no_power")

    async def async_send_command(self, command: Iterable[str], **kwargs: Any) -> None:
        """Press keys one after another; `text:Dune` types in the text field that is open on the TV."""
        presses = [self._press(key) for key in command]
        for _ in range(kwargs[ATTR_NUM_REPEATS]):
            for press in presses:
                await self.coordinator.command(**press)
                await asyncio.sleep(kwargs.get(ATTR_DELAY_SECS, DEFAULT_DELAY_SECS))

    def _press(self, key: str) -> dict[str, Any]:
        if key.startswith(TEXT):
            return {"kind": "text", "v": key.removeprefix(TEXT)}
        if key not in COMMANDS:
            raise ServiceValidationError(
                translation_domain=DOMAIN,
                translation_key="unknown_key",
                translation_placeholders={"key": key, "keys": ", ".join(COMMANDS)},
            )
        return COMMANDS[key]
