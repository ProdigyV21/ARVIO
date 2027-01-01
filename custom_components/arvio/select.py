"""The choices a player has: sound, subtitles and source."""

from dataclasses import dataclass
from typing import Any

from homeassistant.components.select import SelectEntity, SelectEntityDescription
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .coordinator import ArvioConfigEntry, ArvioCoordinator
from .entity import ArvioEntity

PARALLEL_UPDATES = 0

OFF = "off"


@dataclass(frozen=True, kw_only=True)
class ArvioSelectDescription(SelectEntityDescription):
    """One list of the player."""

    tracks: str
    can_be_off: bool = False


SELECTS = (
    ArvioSelectDescription(key="audio", translation_key="audio", tracks="audio"),
    ArvioSelectDescription(key="subtitle", translation_key="subtitle", tracks="subtitles", can_be_off=True),
    ArvioSelectDescription(key="source", translation_key="source", tracks="sources"),
)


async def async_setup_entry(hass: HomeAssistant, entry: ArvioConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    """Add the choices of one TV."""
    async_add_entities(ArvioSelect(entry.runtime_data, description) for description in SELECTS)


class ArvioSelect(ArvioEntity, SelectEntity):
    """One choice."""

    entity_description: ArvioSelectDescription

    def __init__(self, coordinator: ArvioCoordinator, description: ArvioSelectDescription) -> None:
        """Set up the choice."""
        super().__init__(coordinator, description.key)
        self.entity_description = description

    @property
    def _tracks(self) -> dict[str, tuple[int, dict[str, Any]]]:
        """The tracks by a name that only one of them has."""
        named: dict[str, tuple[int, dict[str, Any]]] = {}
        taken = {OFF} if self.entity_description.can_be_off else set()
        for index, track in enumerate((self.coordinator.playback or {}).get(self.entity_description.tracks, [])):
            label = name = track["label"] or str(index + 1)
            count = 1
            while name in taken:
                count += 1
                name = f"{label} ({count})"
            taken.add(name)
            named[name] = (index, track)
        return named

    @property
    def available(self) -> bool:
        """Whether there is something to choose."""
        return super().available and bool(self._tracks)

    @property
    def options(self) -> list[str]:
        """Return the names of the tracks."""
        return [OFF, *self._tracks] if self.entity_description.can_be_off else list(self._tracks)

    @property
    def current_option(self) -> str | None:
        """Return the track that is on."""
        chosen = next((name for name, (_, track) in self._tracks.items() if track["selected"]), None)
        return OFF if chosen is None and self.entity_description.can_be_off else chosen

    async def async_select_option(self, option: str) -> None:
        """Switch to a track; the TV compares the label, because its list can have changed."""
        index, label = -1, ""
        if option in (tracks := self._tracks):
            index, track = tracks[option]
            label = track["label"]
        await self.coordinator.command(self.entity_description.key, i=index, label=label)
