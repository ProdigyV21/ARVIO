"""ARVIO on a TV, phone or tablet in the home network."""

from homeassistant.const import Platform
from homeassistant.core import HomeAssistant

from .coordinator import ArvioConfigEntry, ArvioCoordinator

PLATFORMS = [Platform.MEDIA_PLAYER, Platform.NUMBER, Platform.REMOTE, Platform.SELECT, Platform.SENSOR]


async def async_setup_entry(hass: HomeAssistant, entry: ArvioConfigEntry) -> bool:
    """Set up one TV, which may well be off right now."""
    entry.runtime_data = coordinator = ArvioCoordinator(hass, entry)
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    entry.async_create_background_task(hass, coordinator.listen(), f"{entry.title} state")
    return True


async def async_unload_entry(hass: HomeAssistant, entry: ArvioConfigEntry) -> bool:
    """Forget one TV; its background task ends with the entry."""
    return await hass.config_entries.async_unload_platforms(entry, PLATFORMS)
