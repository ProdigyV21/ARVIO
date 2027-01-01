"""What every ARVIO entity has in common."""

from homeassistant.const import CONF_HOST, CONF_PORT
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.update_coordinator import CoordinatorEntity
from yarl import URL

from .const import DOMAIN
from .coordinator import ArvioCoordinator


class ArvioEntity(CoordinatorEntity[ArvioCoordinator]):
    """An entity of one TV."""

    _attr_has_entity_name = True

    def __init__(self, coordinator: ArvioCoordinator, key: str) -> None:
        """Set up the entity that is this key of the TV."""
        super().__init__(coordinator)
        entry = coordinator.config_entry
        self._attr_unique_id = f"{entry.unique_id}_{key}"
        self._attr_device_info = DeviceInfo(
            identifiers={(DOMAIN, str(entry.unique_id))},
            name=entry.title,
            manufacturer="ARVIO",
            # The phone remote's own page.
            configuration_url=str(URL.build(scheme="http", host=entry.data[CONF_HOST], port=entry.data[CONF_PORT])),
        )

    @property
    def available(self) -> bool:
        """Whether ARVIO is on the TV's screen."""
        return self.coordinator.data is not None

    async def async_update(self) -> None:
        """Nothing to ask for: the TV tells by itself."""
