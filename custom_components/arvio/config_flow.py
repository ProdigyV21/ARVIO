"""Pairs Home Assistant with ARVIO on a TV."""

from collections.abc import Mapping
from typing import Any

from homeassistant.config_entries import SOURCE_REAUTH, SOURCE_RECONFIGURE, ConfigFlow, ConfigFlowResult
from homeassistant.const import CONF_CODE, CONF_HOST, CONF_PORT, CONF_TOKEN
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.aiohttp_client import async_get_clientsession
from homeassistant.helpers.service_info.zeroconf import ZeroconfServiceInfo
import voluptuous as vol

from .api import ArvioClient, ArvioError, ArvioRefused
from .const import DEFAULT_PORT, DOMAIN

CODE_SCHEMA = vol.Schema({vol.Required(CONF_CODE): str})
ADDRESS_SCHEMA = vol.Schema(
    {
        vol.Required(CONF_HOST): str,
        vol.Required(CONF_PORT, default=DEFAULT_PORT): cv.port,
        vol.Required(CONF_CODE): str,
    }
)


class ArvioConfigFlow(ConfigFlow, domain=DOMAIN):
    """Every way in ends with the six digits on the TV's screen."""

    VERSION = 1

    _address: dict[str, Any]
    _name: str

    async def async_step_zeroconf(self, discovery_info: ZeroconfServiceInfo) -> ConfigFlowResult:
        """Handle a TV that announced itself, perhaps at a new address."""
        if not (device := discovery_info.properties.get("id")):
            return self.async_abort(reason="not_arvio")
        self._address = {CONF_HOST: discovery_info.host, CONF_PORT: discovery_info.port}
        self._name = discovery_info.name.removesuffix(f".{discovery_info.type}")
        await self.async_set_unique_id(device)
        self._abort_if_unique_id_configured(updates=self._address)
        self.context["title_placeholders"] = {"name": self._name}
        return await self.async_step_pair()

    async def async_step_pair(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        """Ask for the code of a TV whose address is known."""
        return await self._pair("pair", CODE_SCHEMA, user_input)

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        """Ask for the address too."""
        return await self._pair("user", ADDRESS_SCHEMA, user_input)

    async def async_step_reconfigure(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        """Move to another address, where the TV does not announce it."""
        schema = self.add_suggested_values_to_schema(ADDRESS_SCHEMA, self._get_reconfigure_entry().data)
        return await self._pair("reconfigure", schema, user_input)

    async def async_step_reauth(self, entry_data: Mapping[str, Any]) -> ConfigFlowResult:
        """Handle a TV that unpaired everything."""
        self._address = {CONF_HOST: entry_data[CONF_HOST], CONF_PORT: entry_data[CONF_PORT]}
        self._name = self._get_reauth_entry().title
        return await self.async_step_pair()

    async def _pair(self, step: str, schema: vol.Schema, user_input: dict[str, Any] | None) -> ConfigFlowResult:
        errors = {}
        if user_input is not None:
            address = self._address if step == "pair" else {CONF_HOST: user_input[CONF_HOST].strip(), CONF_PORT: user_input[CONF_PORT]}
            try:
                client = ArvioClient(async_get_clientsession(self.hass), **address)
                # The TV shows the code in two halves.
                paired = await client.pair(user_input[CONF_CODE].replace(" ", ""))
                device, name, token = paired["id"], paired["device"], paired[CONF_TOKEN]
            except ArvioRefused:
                errors["base"] = "wrong_code"
            except ArvioError, KeyError, ValueError:
                errors["base"] = "cannot_connect"
            else:
                return await self._finish(device, name, {**address, CONF_TOKEN: token})
        return self.async_show_form(
            step_id=step,
            data_schema=self.add_suggested_values_to_schema(schema, user_input),
            errors=errors,
            description_placeholders={"name": self._name} if step == "pair" else None,
        )

    async def _finish(self, device: str, name: str, data: dict[str, Any]) -> ConfigFlowResult:
        await self.async_set_unique_id(device, raise_on_progress=False)
        if self.source in (SOURCE_REAUTH, SOURCE_RECONFIGURE):
            self._abort_if_unique_id_mismatch(reason="another_tv")
            entry = self._get_reauth_entry() if self.source == SOURCE_REAUTH else self._get_reconfigure_entry()
            return self.async_update_reload_and_abort(entry, data=data)
        self._abort_if_unique_id_configured(updates=data)
        return self.async_create_entry(title=name, data=data)
