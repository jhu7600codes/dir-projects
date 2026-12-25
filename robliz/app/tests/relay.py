# test helper only: lets godot reach the server from behind a https proxy.
# listens on 127.0.0.1:9911 and forwards with tls that is verified by the system store.
import asyncio,os,ssl,sys,re
H=sys.argv[1]; px=re.match(r'http://([^:/]+):(\d+)',os.environ['HTTPS_PROXY']); ctx=ssl.create_default_context(cafile=os.environ.get('SSL_CERT_FILE'))
async def pipe(r,w):
    try:
        while (b:=await r.read(65536)): w.write(b); await w.drain()
    except Exception: pass
    finally: w.close()
async def go(r,w):
    try:
        h=await r.readuntil(b'\r\n\r\n'); h=re.sub(rb'(?im)^host:.*?\r\n',b'Host: '+H.encode()+b'\r\n',h)
        a,b=await asyncio.open_connection(px[1],int(px[2])); b.write(f'CONNECT {H}:443 HTTP/1.1\r\nHost: {H}:443\r\n\r\n'.encode()); x=await a.readuntil(b'\r\n\r\n')
        if b' 200' not in x[:20]: print(x[:200],flush=True); w.close(); return
        await b.start_tls(ctx,server_hostname=H); b.write(h); await asyncio.gather(pipe(r,b),pipe(a,w))
    except Exception as e: print('relay',repr(e),flush=True); w.close()
async def m(): 
    async with await asyncio.start_server(go,'127.0.0.1',9911) as s: await s.serve_forever()
asyncio.run(m())
