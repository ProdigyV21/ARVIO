"""When the film is over."""

from datetime import datetime, timedelta

from homeassistant.components.sensor import SensorDeviceClass, SensorEntity
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import ArvioConfigEntry
from .entity import ArvioEntity

PARALLEL_UPDATES = 0

# A new answer from the TV moves the end by a fraction of a second, which is no news.
SAME = timedelta(seconds=5)


async def async_setup_entry(hass: HomeAssistant, entry: ArvioConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    """Add the sensor of one TV."""
    async_add_entities([ArvioEndsAt(entry.runtime_data, "ends_at")])


class ArvioEndsAt(ArvioEntity, SensorEntity):
    """The time at which what plays now ends; unknown while it is paused."""

    _attr_translation_key = "ends_at"
    _attr_device_class = SensorDeviceClass.TIMESTAMP

    @callback
    def _handle_coordinator_update(self) -> None:
        end = self._end()
        if not (end and self._attr_native_value and abs(end - self._attr_native_value) < SAME):
            self._attr_native_value = end
        super()._handle_coordinator_update()

    def _end(self) -> datetime | None:
        playback = self.coordinator.playback
        if not playback or not (playback["playing"] or playback["loading"]) or not playback["duration"]:
            return None
        left = (playback["duration"] - playback["position"]) / playback["speed"]
        return self.coordinator.received + timedelta(milliseconds=left)
