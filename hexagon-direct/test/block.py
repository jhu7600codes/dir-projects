# pretends to be a provider that blocks: drops a hello with the site's name in one piece,
# and freezes every connection after 16 kb. everything else goes to the real site.
import asyncio,os,re,sys
px=re.match(r'http://([^:/]+):(\d+)',os.environ['HTTPS_PROXY']); PORT=int(sys.argv[1]); MODE=sys.argv[2]; stats={'cut':0,'drop':0,'ok':0,'most':0}
def record_has_name(b):
    n=int.from_bytes(b[3:5],'big')+5; return b'hxagon.xyz' in b[:n]
async def go(r,w):
    try:
        host=(await r.readline()).decode().strip(); f=await r.read(65536)
        if MODE=='record': # a smarter one puts packets back together first
            while len(f)<int.from_bytes(f[3:5],'big')+5: f+=await r.read(65536)
        bad={'none':False,'packet':b'hxagon.xyz' in f,'record':record_has_name(f)}[MODE]
        if bad: stats['drop']+=1; await asyncio.sleep(30); return
        stats['ok']+=1; a,b=await asyncio.open_connection(px[1],int(px[2])); b.write(f'CONNECT {host}:443 HTTP/1.1\r\nHost: {host}:443\r\n\r\n'.encode()); await a.readuntil(b'\r\n\r\n'); b.write(f)
        async def up():
            while (d:=await r.read(65536)): b.write(d); await b.drain()
        t=asyncio.create_task(up()); n=0
        while (d:=await a.read(4096)):
            n+=len(d)
            if n>16384: stats['cut']+=1; await asyncio.sleep(30); break
            stats['most']=max(stats['most'],n); w.write(d); await w.drain()
        t.cancel(); b.close()
    except Exception: pass
    finally:
        w.close(); open(sys.argv[3],'w').write(str(stats))
async def m():
    async with await asyncio.start_server(go,'127.0.0.1',PORT) as s: await s.serve_forever()
asyncio.run(m())
