import sys
def vint(b,i):
    f=b[i]; n=1; m=0x80
    while not f&m: m>>=1; n+=1
    v=f&(m-1)
    for k in range(1,n): v=(v<<8)|b[i+k]
    return v,n
def rid(b,i):
    f=b[i]; n=1; m=0x80
    while not f&m: m>>=1; n+=1
    return int.from_bytes(b[i:i+n],'big'),n
b=bytearray(open(sys.argv[1],'rb').read())
i=0
eid,n=rid(b,i); sz,sn=vint(b,i+n); i+=n+sn+sz  # EBML header
eid,n=rid(b,i); assert eid==0x18538067; sz,sn=vint(b,i+n); i+=n+sn
seg_end=i+sz if sz < (1<<56)-1 else len(b)
cues=0
while i<seg_end and i<len(b):
    eid,n=rid(b,i); sz,sn=vint(b,i+n); L=n+sn+sz
    if eid==0x114D9B74:  # SeekHead: retarget the Cues entry
        j=b.find(bytes.fromhex('53AB841C53BB6B'),i,i+L)
        if j>=0: b[j+3:j+7]=bytes.fromhex('1254C367')
    if eid==0x1C53BB6B:
        b[i:i+9]=bytes([0xEC,0x01])+(L-9).to_bytes(7,'big'); cues+=1
    i+=L
print('cues removed:',cues)
open(sys.argv[2],'wb').write(b)
