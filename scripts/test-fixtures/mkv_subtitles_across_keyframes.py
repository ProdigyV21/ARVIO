"""Makes app/src/test/resources/mkv/subtitles_across_keyframes.mkv: 40 s of video with a keyframe
every 5 s, and a PGS, a VobSub and an SRT track with lines at 3-6 s, 8-11 s and so on, so that every
line starts before a keyframe and ends after it. Needs Pillow and ffmpeg.
"""
import subprocess
import struct
from PIL import Image, ImageDraw
def seg(t,typ,b): return b'PG'+struct.pack('>IIBH',int(t*90000),0,typ,len(b))+b
def rle(im):
    out=bytearray(); w,h=im.size; px=im.load()
    for y in range(h):
        x=0
        while x<w:
            c=px[x,y]; n=1
            while x+n<w and px[x+n,y]==c and n<16383: n+=1
            if c and n<3: out+=bytes([c])*n
            elif c: out+= bytes([0,0x80|n,c]) if n<64 else bytes([0,0xC0|n>>8,n&255,c])
            else: out+= bytes([0,n]) if n<64 else bytes([0,0x40|n>>8,n&255])
            x+=n
        out+=b'\0\0'
    return bytes(out)
W,H=320,180; w,h=60,12; X,Y=130,150
o=bytearray(); n=0; srt=''
def tc(s): return f'00:00:{s:02d},000'
for k,s in enumerate(range(3,38,5)):   # 3-6, 8-11, ... ; keyframes every 5 s: 5, 10, 15
    im=Image.new('L',(w,h),1); d=ImageDraw.Draw(im); d.rectangle((4,4,4+k*6,8),fill=2)
    pcs=struct.pack('>HHBHBBBB',W,H,0x10,n,0x80,0,0,1)+struct.pack('>HBBHH',0,0,0,X,Y)
    wds=struct.pack('>BBHHHH',1,0,X,Y,w,h)
    pds=bytes([0,0,1,16,128,128,255,2,210,146,16,255])
    r=rle(im); ods=struct.pack('>HBB',0,0,0xC0)+(len(r)+4).to_bytes(3,'big')+struct.pack('>HH',w,h)+r
    for t,b in((0x16,pcs),(0x17,wds),(0x14,pds),(0x15,ods),(0x80,b'')): o+=seg(s,t,b)
    n+=1
    for t,b in((0x16,struct.pack('>HHBHBBBB',W,H,0x10,n,0,0,0,0)),(0x17,wds),(0x80,b'')): o+=seg(s+3,t,b)
    n+=1
    srt+=f'{k+1}\n{tc(s)} --> {tc(s+3)}\nline {s}\n\n'
open('pic.sup','wb').write(o); open('t.srt','w').write(srt)

subprocess.run("""ffmpeg -v error -y -f lavfi -i testsrc=s=320x180:r=10:d=40 -itsoffset 3 -i pic.sup
 -itsoffset 3 -fix_sub_duration -i pic.sup -i t.srt -map 0:v -map 1:s -map 2:s -map 3:s -c:v libx264
 -preset veryslow -crf 45 -bf 0 -g 50 -keyint_min 50 -sc_threshold 0 -c:s:0 copy -c:s:1 dvdsub
 -c:s:2 srt -cluster_time_limit 1000 subtitles_across_keyframes.mkv""".split(), check=True)
