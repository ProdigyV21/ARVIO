# ARVIO in Home Assistant

See and control ARVIO on your TV from Home Assistant: dashboards, automations and voice. Everything stays on your home network. The integration uses ARVIO's own [phone remote](#how-it-works), so nothing extra runs on the TV.

It needs Home Assistant 2026.10 or newer, and an ARVIO version for Android TV, Google TV, Fire TV, phone or tablet that has **Phone remote** in its settings. The Samsung TV app has no phone remote yet.

## Install

**With [HACS](https://hacs.xyz):** open HACS, choose **Custom repositories** in the menu, add `https://github.com/ProdigyV21/ARVIO` as an **Integration** and download ARVIO. This works from the first ARVIO release after 2.7: HACS looks at the newest release, and 2.7 does not contain the integration. Until then, copy it by hand.

**By hand:** copy the folder [`custom_components/arvio`](../custom_components/arvio) to `custom_components/arvio` in your Home Assistant configuration folder.

Restart Home Assistant after either.

## Connect your TV

1. On the TV, open **Settings → System → Phone remote** in ARVIO and switch on **Control on this network**. Leave that page open.
2. In Home Assistant, open **Settings → Devices & services**. ARVIO shows up as discovered. Choose **Add** and enter the six digits on the TV.

Is it not discovered? Choose **Add integration → ARVIO** and type the address on the TV too. In `192.168.1.20:8120`, the host is `192.168.1.20` and the port is `8120`.

Repeat this for every TV. **Unpair all phones** on the TV also unpairs Home Assistant, which then asks for the new code. After ARVIO is reinstalled or its data is cleared, remove the TV from Home Assistant and add it again.

## What you get

| Entity | What it does |
| --- | --- |
| Media player | Title, artwork and position. Play, pause, stop, seek, volume up and down, next and previous episode or channel. Browse and search. |
| Audio, Subtitles, Source | Choose a track or another source while something plays. |
| Sleep timer | Minutes until ARVIO pauses and makes way for the TV's screensaver. 0 switches it off. The time left is known only while something plays. |
| Subtitle timing, Speed | For films and episodes. |
| Ends at | The time at which the film or episode ends. Unknown while it is paused. |
| Remote | Presses keys and types. |

The media player is **off** while ARVIO is not on the TV's screen, **on** while ARVIO asks who is watching, and **idle** while you browse in ARVIO.

### Browse, search and voice

The media browser shows Continue Watching, your watchlist, ARVIO's built-in Home rows, episodes and Live TV, for the profile that is open on the TV. Home rows from add-ons and lists are not shown. A row shows up to 60 titles and Live TV up to 200 channels, your favourites first; search finds the others. A kids profile keeps its limits.

With Assist, say for example "Play Dune on the living room TV". Home Assistant plays the first result. A series goes on where you left off, and the exact name of a channel opens that channel.

### Play something from an automation

```yaml
action: media_player.play_media
target:
  entity_id: media_player.living_room
data:
  media_content_type: movie
  media_content_id: "438631"
```

| `media_content_type` | `media_content_id` |
| --- | --- |
| `movie` | The TMDB number, such as `438631` |
| `tvshow` | The TMDB number. ARVIO picks the next episode. |
| `episode` | TMDB number, season and episode, such as `1396/2/5` |
| `channel` | The id from the media browser |

### Press keys

```yaml
action: remote.send_command
target:
  entity_id: remote.living_room_remote
data:
  command: [down, down, ok]
```

Keys: `up`, `down`, `left`, `right`, `ok`, `back`, `home`, `play`, `pause`, `playpause`, `rewind`, `forward`, `next`, `previous`, `channelup`, `channeldown`, `lastchannel`, `volumeup`, `volumedown`, `mute` and `0` to `9`. `text:Dune` types in the text field that is open on the TV.

### Movie lights

This blueprint dims your lights when a film or episode plays, and puts them back when you pause or stop.

[![Import the blueprint](https://my.home-assistant.io/badges/blueprint_import.svg)](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2FProdigyV21%2FARVIO%2Fblob%2Fmain%2Fhome-assistant%2Fblueprints%2Fmovie_lights.yaml)

## What it cannot do

- **Switch the TV on, or open ARVIO.** ARVIO answers only while it is on the screen. Home Assistant's [Android TV Remote](https://www.home-assistant.io/integrations/androidtv_remote/) integration can do both, so use that first in an automation and wait until the ARVIO player is `idle`. For that, switch on **Skip Profile Selection** in ARVIO's settings; a profile with a PIN is always asked for.
- **Set the volume to an exact level,** or tell what it is.
- **Show what the Music tab plays.** There, the keys `play` and `pause` both switch between playing and paused.
- **Pause for certain before the first picture.** A film that is still starting can go on by itself, so let an automation wait or pause again. A pause does not stop the countdown to the next episode either; `media_player.media_stop` does.
- **Play or pause a channel, or stop when nothing is open.** Home Assistant refuses a button that does nothing at that moment, also seek, next and previous, and stops the automation. Add `continue_on_error: true` to that step, or check the player first: `media_content_type` is `movie` or `tvshow` when play and pause work.
- **Play or pause a film that a phone casts.** Use the phone for that.

## How it works

ARVIO serves its phone remote on the home network (`app/src/main/kotlin/com/arflix/tv/remote`) and announces it as `_arvio-remote._tcp`. The integration pairs as a phone does and keeps one request open, which the TV answers as soon as something changes. Connections are not encrypted, as with the phone remote: use it on a network you trust.

To work on the integration, use Linux, macOS or WSL with Python 3.14:

```sh
cd home-assistant
pip install -r requirements-test.txt
python -m pytest
```
