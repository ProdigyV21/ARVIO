"""The sleep timer, and what a player can adjust."""

from collections.abc import Callable
from dataclasses import dataclass
from datetime import timedelta
from math import ceil
from typing import Any

from homeassistant.components.number import NumberEntity, NumberEntityDescription, NumberMode
from homeassistant.const import EntityCategory, UnitOfTime
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import ArvioConfigEntry, ArvioCoordinator
from .entity import ArvioEntity

PARALLEL_UPDATES = 0
# Only the sleep timer is polled: it counts down without news from the TV.
SCAN_INTERVAL = timedelta(minutes=1)


@dataclass(frozen=True, kw_only=True)
class ArvioNumberDescription(NumberEntityDescription):
    """One value: how to read it, and the command that sets it."""

    value: Callable[[ArvioCoordinator, dict[str, Any]], float]
    command: Callable[[float], dict[str, Any]]
    counts_down: bool = False


def _minutes_left(coordinator: ArvioCoordinator, playback: dict[str, Any]) -> float:
    left = playback.get("sleepLeft")
    return 0 if left is None else max(0, ceil((timedelta(milliseconds=left) - coordinator.since_received) / timedelta(minutes=1)))


NUMBERS = (
    ArvioNumberDescription(
        key="sleep",
        translation_key="sleep",
        native_unit_of_measurement=UnitOfTime.MINUTES,
        native_min_value=0,
        native_max_value=480,
        native_step=1,
        mode=NumberMode.BOX,
        value=_minutes_left,
        command=lambda value: {"kind": "sleep", "min": round(value)},
        counts_down=True,
    ),
    ArvioNumberDescription(
        key="subtitle_delay",
        translation_key="subtitle_delay",
        entity_category=EntityCategory.CONFIG,
        native_unit_of_measurement=UnitOfTime.SECONDS,
        native_min_value=-120,
        native_max_value=120,
        native_step=0.1,
        mode=NumberMode.BOX,
        value=lambda _, playback: playback["subtitleDelay"] / 1000,
        command=lambda value: {"kind": "subtitledelay", "ms": round(value * 1000)},
    ),
    ArvioNumberDescription(
        key="speed",
        translation_key="speed",
        entity_category=EntityCategory.CONFIG,
        native_min_value=0.25,
        native_max_value=3,
        native_step=0.05,
        value=lambda _, playback: round(playback["speed"], 2),
        command=lambda value: {"kind": "speed", "v": value},
    ),
)


async def async_setup_entry(hass: HomeAssistant, entry: ArvioConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    """Add the values of one TV."""
    async_add_entities(ArvioNumber(entry.runtime_data, description) for description in NUMBERS)


class ArvioNumber(ArvioEntity, NumberEntity):
    """One value."""

    entity_description: ArvioNumberDescription

    def __init__(self, coordinator: ArvioCoordinator, description: ArvioNumberDescription) -> None:
        """Set up the value."""
        super().__init__(coordinator, description.key)
        self.entity_description = description

    @property
    def should_poll(self) -> bool:
        """Whether the value changes by itself."""
        return self.entity_description.counts_down

    @property
    def available(self) -> bool:
        """Whether the value can be set: the sleep timer always, the others while a film plays."""
        if self.entity_description.counts_down:
            return super().available
        playback = self.coordinator.playback
        return bool(playback and not playback["live"])

    @property
    def native_value(self) -> float | None:
        """Return the value; the TV only tells it while something plays."""
        playback = self.coordinator.playback
        return self.entity_description.value(self.coordinator, playback) if playback else None

    async def async_set_native_value(self, value: float) -> None:
        """Set the value."""
        await self.coordinator.command(**self.entity_description.command(value))
