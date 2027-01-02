#!/bin/bash
# fixture.sh: what the app needs to play without anyone's account, on the Mac itself (the simulator sees it as 127.0.0.1).
#   :8850  an add-on that has a source for every title (/manifest.json)
#   :8009  something that answers like a Chromecast
#   :8767  a playlist with a guide (/playlist.m3u, /guide.xml.gz)
cd "$(dirname "$0")"; F=/tmp/arvio-fixture; mkdir -p $F/films $F/tv
command -v ffmpeg > /dev/null || brew install -q ffmpeg > /dev/null 2>&1
if [ ! -f $F/films/film.mkv ]; then
  python3 - $F <<'P'
import sys
t = lambda s: f"{s // 3600:02d}:{s // 60 % 60:02d}:{s % 60:02d},000"
for l, w in (("en", "English line"), ("nl", "Nederlandse regel")):
    open(f"{sys.argv[1]}/{l}.srt", "w").write("\n".join(f"{i + 1}\n{t(i * 4)} --> {t(i * 4 + 3)}\n{w} {i + 1}\n" for i in range(150)))
P
  printf ';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1\nSTART=0\nEND=90\ntitle=Opening\n[CHAPTER]\nTIMEBASE=1/1\nSTART=90\nEND=600\ntitle=The rest\n' > $F/ch.txt
  ffmpeg -v error -y -f lavfi -i testsrc2=s=1280x720:r=24 -f lavfi -i "sine=440:r=48000" -f lavfi -i "sine=660:r=48000" -i $F/en.srt -i $F/nl.srt -i $F/ch.txt -map 0 -map 1 -map 2 -map 3 -map 4 -map_metadata 5 -map_chapters 5 -t 600 \
    -c:v libx264 -preset ultrafast -b:v 1500k -g 48 -pix_fmt yuv420p -c:a:0 aac -c:a:1 ac3 -c:s srt \
    -metadata:s:a:0 language=eng -metadata:s:a:1 language=nld -metadata:s:s:0 language=eng -metadata:s:s:1 language=nld $F/films/film.mkv
fi
ls -lh $F/films
# Films come from the Mac's own address: a Chromecast can't be sent to 127.0.0.1.
export LAN=$(ipconfig getifaddr en0 || ipconfig getifaddr en1)
python3 chromecast.py 8009 > $F/cast.txt 2>&1 < /dev/null &
cp addon.py $F/films/; (cd $F/films; exec python3 addon.py 8850) > /dev/null 2>&1 < /dev/null &
python3 ../../benchmark/livetv-fixture/make_page_fixture.py --out $F/tv --base http://127.0.0.1:8767 --channels 120
sed -i.bak '1s|.*|#EXTM3U x-tvg-url="http://127.0.0.1:8767/guide.xml.gz"|' $F/tv/playlist.m3u
(cd $F/tv; exec python3 -m http.server 8767) > /dev/null 2>&1 < /dev/null &
sleep 2; curl -s http://127.0.0.1:8850/manifest.json; echo; curl -s http://127.0.0.1:8767/playlist.m3u | head -3
