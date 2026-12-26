#!/usr/bin/env python3
"""Playlist and guide for looking at the TV page and the Sports page: long names, holes, live games.

    python make_page_fixture.py --out fixture --base http://10.0.2.2:8767
    python -m http.server 8767 --directory fixture
Playlist http://10.0.2.2:8767/playlist.m3u, guide http://10.0.2.2:8767/guide.xml.gz
Make it again on the day of the test: all times are around now.
"""
import argparse, gzip, os, random
from datetime import datetime, timedelta, timezone
from xml.sax.saxutils import escape

STREAMS = ["https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
           "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8"]
GROUPS = ["NL| Algemeen", "NL| Sport", "NL| Kids", "UK| Entertainment", "UK| Sport", "DE| Allgemein", "Movies", "News", "Music", "Documentary"]
SHOWS = ["Evening News", "A Very Long Programme Title That Does Not Fit In A Short Block", "Quiz", "Nature Files", "Late Show", "Weather",
         "Classic Cinema: The Long Road Home", "Cooking Today", "World Report", "Cartoon Hour"]
GAMES = [("Ajax", "PSV", "Football: Eredivisie"), ("Feyenoord", "FC Twente", "Football: Eredivisie"), ("Arsenal", "Chelsea", "Football: Premier League"),
         ("Liverpool", "Tottenham Hotspur", "Football: Premier League"), ("Real Madrid", "Barcelona", "Football: La Liga"), ("Bayern Munich", "Borussia Dortmund", "Football: Bundesliga"),
         ("Los Angeles Lakers", "Boston Celtics", "Basketball: NBA"), ("Chicago Bulls", "Miami Heat", "Basketball: NBA"), ("Novak Djokovic", "Carlos Alcaraz", "Tennis: ATP"),
         ("Netherlands", "Germany", "Football: Friendly"), ("Dallas Cowboys", "Green Bay Packers", "American Football: NFL"), ("Toronto Maple Leafs", "Montreal Canadiens", "Ice Hockey: NHL")]
t = lambda x: x.strftime("%Y%m%d%H%M%S +0000")

ap = argparse.ArgumentParser(); ap.add_argument("--out", default="fixture"); ap.add_argument("--base", default="http://10.0.2.2:8767")
ap.add_argument("--channels", type=int, default=600); a = ap.parse_args()
rnd = random.Random(5); os.makedirs(a.out, exist_ok=True)
now = datetime.now(timezone.utc).replace(second=0, microsecond=0)
start, end = now.replace(minute=0) - timedelta(hours=8), now + timedelta(hours=40)
m3u, chans, progs, game = ["#EXTM3U"], [], [], 0
for i in range(a.channels):
    group = GROUPS[i * len(GROUPS) // a.channels]
    prefix = group.split("|")[0] + "| " if "|" in group else ""
    sport = "Sport" in group
    name = f"{prefix}{'Sport' if sport else 'Channel'} {i + 1} {['HD', 'FHD', '4K', ''][i % 4]}".strip()
    m3u += [f'#EXTINF:-1 tvg-id="c{i}.test" tvg-name="{name}" group-title="{group}",{name}', f"{STREAMS[i % len(STREAMS)]}?c={i}"]
    if i % 11 == 5: continue                      # no guide at all
    chans.append(f'<channel id="c{i}.test"><display-name>{escape(name)}</display-name></channel>')
    cur, k = start + timedelta(minutes=(i * 17) % 60), i
    while cur < end:
        stop = cur + timedelta(minutes=[25, 70, 40, 95, 55, 5, 120, 45][k % 8])
        cat, title = "Entertainment", SHOWS[k % len(SHOWS)]
        if sport and k % 2 == 0:
            home, away, cat = GAMES[game % len(GAMES)]; game += 1
            title, stop = f"{home} vs {away}", cur + timedelta(minutes=115)
        if i % 7 != 3 or k % 3:                   # some holes
            progs.append(f'<programme start="{t(cur)}" stop="{t(stop)}" channel="c{i}.test"><title>{escape(title)}</title><desc>{escape(title)}. Description of this programme, long enough for two lines on the television screen.</desc><category>{escape(cat)}</category></programme>')
        cur, k = stop, k + 1
open(f"{a.out}/playlist.m3u", "w", encoding="utf-8").write("\n".join(m3u) + "\n")
gzip.open(f"{a.out}/guide.xml.gz", "wt", encoding="utf-8").write('<?xml version="1.0" encoding="UTF-8"?>\n<tv>' + "\n".join(chans + progs) + "</tv>")
print(a.channels, "channels", len(progs), "programmes", game, "games")
