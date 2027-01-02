"""Keeps up with what one TV is doing."""

import asyncio
from datetime import timedelta
import logging
from typing import Any

from homeassistant.config_entries import ConfigEntry
from homeassistant.const import CONF_HOST, CONF_PORT, CONF_TOKEN
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.aiohttp_client import async_get_clientsession
from homeassistant.helpers.update_coordinator import DataUpdateCoordinator
from homeassistant.util import dt as dt_util

from .api import ArvioClient, ArvioError, ArvioRefused, ArvioUnpaired
from .const import DOMAIN

_LOGGER = logging.getLogger(__name__)

# One lost answer is not a TV that was switched off: the second try follows at once.
RETRY_SECONDS = (1, 10)

type ArvioConfigEntry = ConfigEntry[ArvioCoordinator]


class ArvioCoordinator(DataUpdateCoordinator[dict[str, Any] | None]):
    """The state as the TV last told it; None while ARVIO is not on the TV's screen.

    That is no error, which would be logged every evening when the TV goes off.
    """

    config_entry: ArvioConfigEntry

    def __init__(self, hass: HomeAssistant, entry: ArvioConfigEntry) -> None:
        """Set up the connection to the TV of this entry."""
        super().__init__(hass, _LOGGER, config_entry=entry, name=entry.title)
        self.client = ArvioClient(
            async_get_clientsession(hass),
            entry.data[CONF_HOST],
            entry.data[CONF_PORT],
            entry.data[CONF_TOKEN],
        )
        self.received = dt_util.utcnow()

    @property
    def playback(self) -> dict[str, Any] | None:
        """What plays, or None."""
        return self.data and self.data.get("playback")

    @property
    def since_received(self) -> timedelta:
        """How old the times in the state are."""
        return dt_util.utcnow() - self.received

    async def listen(self) -> None:
        """Ask for the state again and again; the TV answers when it changes."""
        version = ""
        failures = 0
        while True:
            try:
                state = await self.client.state(version)
            except ArvioUnpaired:
                self._heard(None)
                # Home Assistant ignores this while another dialog for the TV is open, and a dialog can be closed: go on asking.
                self.config_entry.async_start_reauth(self.hass)
                version = ""
                await asyncio.sleep(RETRY_SECONDS[1])
                continue
            except ArvioError as err:
                _LOGGER.debug("%s: %s", self.name, err)
                if failures and self.data is not None:
                    self._heard(None)
                # Forget what it knew, so that the TV answers at once when it is back.
                version = ""
                await asyncio.sleep(RETRY_SECONDS[min(failures, 1)])
                failures += 1
                continue
            failures = 0
            # Home Assistant counts the position on at normal speed, so at another speed every answer corrects it.
            if state.get("v") != version or (state.get("playback") or {}).get("speed", 1) != 1:
                version = str(state.get("v"))
                self._heard(state)

    def _heard(self, state: dict[str, Any] | None) -> None:
        self.received = dt_util.utcnow()
        self.async_set_updated_data(state)

    async def command(self, kind: str, **fields: Any) -> None:
        """Send a command, or tell the user why it did not arrive."""
        try:
            await self.client.command({"t": kind, **fields})
        except ArvioError as err:
            raise explained(err) from err

    async def browse(self, what: str, **parameters: str | int) -> dict[str, Any]:
        """Read a list, or tell the user why there is none."""
        try:
            return await self.client.browse(what, **parameters)
        except ArvioError as err:
            raise explained(err) from err


def explained(err: ArvioError) -> HomeAssistantError:
    """Return the error for the user."""
    key = "unreachable"
    if isinstance(err, ArvioUnpaired):
        key = "unpaired"
    elif isinstance(err, ArvioRefused):
        key = err.reason if err.reason in ("no_profile", "no_text_field") else "refused"
    return HomeAssistantError(translation_domain=DOMAIN, translation_key=key)
