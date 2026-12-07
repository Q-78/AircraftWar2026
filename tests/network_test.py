"""Real localhost TCP/HTTP tests; no adb and no emulator operations."""
import socket, subprocess, tempfile, pathlib, os, urllib.request, urllib.parse, urllib.error, json, uuid
root=pathlib.Path(__file__).resolve().parents[1]
java=os.environ.get('AW_JAVA_HOME','/Applications/Android Studio.app/Contents/jbr/Contents/Home')+'/bin/java'
checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
 print('PASS',label,flush=True)
def port():
 with socket.socket() as s:s.bind(('127.0.0.1',0));return s.getsockname()[1]
tcp,http=port(),port()
class Peer:
 def __init__(self,mode):
  self.s=socket.create_connection(('127.0.0.1',tcp),3);self.s.settimeout(3);self.f=self.s.makefile('rb');self.send('JOIN\t'+mode)
 def send(self,s):self.s.sendall((s+'\n').encode())
 def read(self):return self.f.readline().decode().strip()
 def close(self):self.f.close();self.s.close()
def request(data=None,mode='EASY'):
 req=urllib.request.Request(f'http://127.0.0.1:{http}/api/ranks?difficulty={mode}',None if data is None else urllib.parse.urlencode(data).encode())
 with urllib.request.urlopen(req,timeout=3) as r:return json.load(r)
def start(path):
 p=subprocess.Popen([java,'--add-modules','jdk.httpserver','-jar',str(root/'build/server/aircraft-server.jar'),'127.0.0.1',str(tcp),str(http),str(path)],stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)
 assert p.stdout.readline().startswith('READY')
 return p
def stop(p):p.terminate();p.wait(timeout=5)
with tempfile.TemporaryDirectory() as d:
 path=pathlib.Path(d)/'ranks.properties';p=start(path)
 try:
  a=Peer('EASY');check(a.read()=='WAIT','first waits')
  c=Peer('HARD');check(c.read()=='WAIT','different difficulty waits')
  b=Peer('EASY');check(a.read()=='START\t0' and b.read()=='START\t1','same difficulty paired')
  a.send('UPDATE\t30\t0');check(a.read()=='STATE\t30\t0\t0\t0' and b.read()=='STATE\t30\t0\t0\t0','score broadcast both clients')
  a.send('UPDATE\t40\t1');check(a.read()=='STATE\t40\t0\t1\t0' and b.read()=='STATE\t40\t0\t1\t0','one death does not settle')
  b.send('UPDATE\t50\t1');a.read();b.read();check(a.read()=='RESULT\t40\t50\t1' and b.read()=='RESULT\t40\t50\t1','both deaths identical final scores')
  a.close();b.close();c.close()
  a=Peer('NORMAL');a.read();b=Peer('NORMAL');a.read();b.read();a.close();check(b.read().startswith('ABORT'),'disconnect cancels room');b.close()
  a=Peer('NORMAL');check(a.read()=='WAIT','can reconnect after abort');b=Peer('NORMAL');a.read();b.read();a.send('UPDATE\t-1\t0');check(b.read().startswith('ABORT'),'negative score rejected');a.close();b.close()
  a=Peer('EASY');a.read();b=Peer('EASY');a.read();b.read()
  a.s.sendall(b'UPDATE\t0');a.s.sendall(b'\t1\n');a.read();b.read()
  b.send('UPDATE\t0\t1');a.read();b.read();check(a.read()=='RESULT\t0\t0\t-1' and b.read()=='RESULT\t0\t0\t-1','fragmented TCP frame and tie verdict');a.close();b.close()
  subprocess.run([java,'-cp',str(root/'build/network-tests'),'BattleClientChecks',str(tcp)],check=True,timeout=15)
  check(request()==[],'empty cloud leaderboard')
  one=dict(id=str(uuid.uuid4()),name="中文, O'Neil",score=80,difficulty='EASY')
  request(one);request(one);check(len(request())==1,'retry upload idempotent')
  two=dict(id=str(uuid.uuid4()),name='第一名',score=200,difficulty='EASY');request(two)
  check([r['score'] for r in request()]==[200,80],'server sorts scores')
  check(request()[1]['name']==one['name'],'UTF-8 and punctuation roundtrip')
  check(request(mode='HARD')==[],'cloud difficulty filter')
  try:request(dict(one,score=-1));raise AssertionError('accepted negative')
  except urllib.error.HTTPError as e:check(e.code==400,'invalid upload rejected')
  stop(p);p=start(path);check(len(request())==2,'server restart retains records')
  print(f'PASS {checks} network assertions; no emulator used',flush=True)
 finally:stop(p)
