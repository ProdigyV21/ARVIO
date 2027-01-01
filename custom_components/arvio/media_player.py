"""The player on the TV."""

from datetime import datetime
from typing import Any

from homeassistant.components.media_player import (
    BrowseMedia,
    MediaPlayerDeviceClass,
    MediaPlayerEntity,
    MediaPlayerEntityFeature,
    MediaPlayerState,
    MediaType,
    SearchMedia,
    SearchMediaQuery,
)
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .browse import browse, open_command, search
from .coordinator import ArvioConfigEntry
from .entity import ArvioEntity

PARALLEL_UPDATES = 0

ALWAYS = (
    MediaPlayerEntityFeature.BROWSE_MEDIA
    | MediaPlayerEntityFeature.SEARCH_MEDIA
    | MediaPlayerEntityFeature.PLAY_MEDIA
    | MediaPlayerEntityFeature.VOLUME_STEP
)


async def async_setup_entry(hass: HomeAssistant, entry: ArvioConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback) -> None:
    """Add the player of one TV."""
    async_add_entities([ArvioPlayer(entry.runtime_data, "player")])


class ArvioPlayer(ArvioEntity, MediaPlayerEntity):
    """What plays, and the buttons that fit it."""

    _attr_name = None
    _attr_device_class = MediaPlayerDeviceClass.TV

    @property
    def available(self) -> bool:
        """Always: a TV without ARVIO on its screen is off."""
        return True

    @property
    def _playback(self) -> dict[str, Any]:
        return self.coordinator.playback or {}

    @property
    def _is_channel(self) -> bool:
        # A live stream that ARVIO's film player shows has a type, and no channels around it.
        return bool(self._playback.get("live") and not self._playback.get("type"))

    @property
    def state(self) -> MediaPlayerState:
        """Return what the TV is doing."""
        if self.coordinator.data is None:
            return MediaPlayerState.OFF
        if not self._playback:
            return MediaPlayerState.IDLE
        return MediaPlayerState.PLAYING if self._playback["playing"] else MediaPlayerState.PAUSED

    @property
    def supported_features(self) -> MediaPlayerEntityFeature:
        """Return the buttons that do something right now."""
        playback = self._playback
        if not playback:
            return ALWAYS
        features = ALWAYS | MediaPlayerEntityFeature.STOP
        if self._is_channel:
            return features | MediaPlayerEntityFeature.NEXT_TRACK | MediaPlayerEntityFeature.PREVIOUS_TRACK
        features |= MediaPlayerEntityFeature.PLAY | MediaPlayerEntityFeature.PAUSE
        if playback["duration"]:
            features |= MediaPlayerEntityFeature.SEEK
        if playback["next"]:
            features |= MediaPlayerEntityFeature.NEXT_TRACK
        if playback["previous"]:
            features |= MediaPlayerEntityFeature.PREVIOUS_TRACK
        return features

    @property
    def media_content_type(self) -> MediaType | None:
        """Return the kind of title."""
        if not self._playback:
            return None
        if self._is_channel:
            return MediaType.CHANNEL
        return MediaType.TVSHOW if self._playback.get("type") == "tv" else MediaType.MOVIE

    @property
    def media_title(self) -> str | None:
        """Return the film, the episode, or the programme on a channel."""
        title, subtitle = self._playback.get("title"), self._playback.get("subtitle")
        if self.media_content_type == MediaType.TVSHOW and subtitle:
            # "S2 E5 · Breakage": the numbers have attributes of their own.
            return subtitle.partition(" · ")[2] or subtitle
        return (subtitle or title) if self._is_channel else title

    @property
    def media_series_title(self) -> str | None:
        """Return the series of an episode."""
        return self._playback.get("title") if self.media_content_type == MediaType.TVSHOW else None

    @property
    def media_season(self) -> str | None:
        """Return the season of an episode."""
        season = self._playback.get("season")
        return None if season is None else str(season)

    @property
    def media_episode(self) -> str | None:
        """Return the number of an episode."""
        episode = self._playback.get("episode")
        return None if episode is None else str(episode)

    @property
    def media_channel(self) -> str | None:
        """Return the channel."""
        return self._playback.get("title") if self._is_channel else None

    @property
    def media_image_url(self) -> str | None:
        """Return the picture, or the logo of a channel."""
        return self._playback.get("artwork")

    @property
    def media_duration(self) -> int | None:
        """Return the length in seconds; live streams have none."""
        return self._playback.get("duration", 0) // 1000 or None

    @property
    def media_position(self) -> float | None:
        """Return the position when the TV last told it."""
        return self._playback["position"] / 1000 if self.media_duration else None

    @property
    def media_position_updated_at(self) -> datetime | None:
        """Return when that was; Home Assistant counts on from there."""
        return self.coordinator.received if self.media_duration else None

    async def async_media_play(self) -> None:
        """Go on."""
        await self._set_playing(True)

    async def async_media_pause(self) -> None:
        """Pause."""
        await self._set_playing(False)

    async def _set_playing(self, playing: bool) -> None:
        # The TV only has a key that switches between the two.
        if self._playback and self._playback["playing"] != playing:
            # First, so that a second call that comes at once does not switch it back.
            self.coordinator.assume(playing=playing)
            await self.coordinator.command("key", k="playpause")

    async def async_media_stop(self) -> None:
        """Leave the player."""
        await self.coordinator.command("home")

    async def async_media_next_track(self) -> None:
        """Go to the next episode or channel."""
        await self._step("next", 1)

    async def async_media_previous_track(self) -> None:
        """Go to the previous episode or channel."""
        await self._step("previous", -1)

    async def _step(self, key: str, by: int) -> None:
        if self._is_channel:
            await self.coordinator.command("channelstep", by=by)
        else:
            await self.coordinator.command("key", k=key)

    async def async_media_seek(self, position: float) -> None:
        """Jump to a position in seconds."""
        position_ms = round(position * 1000)
        await self.coordinator.command("seek", ms=position_ms)
        self.coordinator.assume(position=position_ms)

    async def async_volume_up(self) -> None:
        """Turn the TV up one step."""
        await self.coordinator.command("key", k="volumeup")

    async def async_volume_down(self) -> None:
        """Turn the TV down one step."""
        await self.coordinator.command("key", k="volumedown")

    async def async_play_media(self, media_type: MediaType | str, media_id: str, **kwargs: Any) -> None:
        """Play a title or a channel."""
        await self.coordinator.command(**open_command(media_type, media_id))

    async def async_browse_media(
        self, media_content_type: MediaType | str | None = None, media_content_id: str | None = None
    ) -> BrowseMedia:
        """Look through what the profile on the TV sees."""
        return await browse(self.coordinator, media_content_type, media_content_id)

    async def async_search_media(self, query: SearchMediaQuery) -> SearchMedia:
        """Search what the profile on the TV may see."""
        return await search(self.coordinator, query)
