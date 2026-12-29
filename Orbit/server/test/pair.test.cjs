const {test}=require('node:test');
const {once}=require('node:events');
const assert=require('node:assert/strict');
const {WebSocket}=require('ws');
const {createOrbit}=require('../index.cjs');

async function service(t){
  const s=createOrbit();
  s.listen(0,'127.0.0.1');await once(s,'listening');
  const base='http://127.0.0.1:'+s.address().port,open=[];
  t.after(()=>{for(const w of open)w.terminate();s.close()});
  return {base,join:(role,id='a'.repeat(32))=>{
    const socket=new WebSocket(base.replace('http','ws')+'/pair',{origin:role==='mac'?base:undefined});
    open.push(socket);socket.on('open',()=>socket.send(JSON.stringify({role,id})));
    return socket;
  }};
}
const read=async w=>JSON.parse((await once(w,'message'))[0]);
test('Only intended public files can be served',async t=>{
  const {base}=await service(t);
  const res=await fetch(base);
  assert.equal(res.status,200);assert.match(await res.text(),/Scan QR code/);
  for(const url of ['/server/index.cjs','/android/src/main/AndroidManifest.xml','/.env','/package.json','/%2e%2e%2Fserver/index.cjs'])
    assert.equal((await fetch(base+url)).status,404);
  const apk=await fetch(base+'/Orbit.apk',{method:'HEAD'});
  assert.equal(apk.status,200);assert.match(apk.headers.get('content-disposition'),/attachment/);
});
test('One invitation accepts only one phone and closes with its owner',async t=>{
  const {join}=await service(t);
  const mac=join('mac');assert.equal((await read(mac)).type,'ready');
  const next=read(mac),phone=join('phone');assert.equal((await read(phone)).type,'joined');
  assert.equal((await next).type,'joined');
  assert.equal((await once(join('phone'),'close'))[0],1008);
  const sig={body:'example',mac:'b'.repeat(64)};
  mac.send(JSON.stringify(sig));assert.deepEqual(await read(phone),{type:'signal',...sig});
  phone.send(JSON.stringify(sig));assert.deepEqual(await read(mac),{type:'signal',...sig});
  const left=once(phone,'close');mac.close();assert.equal((await left)[0],1000);
  assert.equal((await once(join('phone'),'close'))[0],1008);
});
test('Rejects malformed IDs, unknown rooms and malformed signal envelopes',async t=>{
  const {join}=await service(t);
  assert.equal((await once(join('mac','bad id'),'close'))[0],1008);
  assert.equal((await once(join('phone'),'close'))[0],1008);
  const mac=join('mac');await read(mac);
  const phone=join('phone');await read(phone);
  const close=once(phone,'close');phone.send('{"body":"unsigned"}');assert.equal((await close)[0],1008);
});
test('Legacy deployment passwords do not prompt or block pairing',async t=>{
  const prior=process.env.ORBIT_PASSWORD;
  process.env.ORBIT_PASSWORD='example-only';
  t.after(()=>{if(prior===undefined)delete process.env.ORBIT_PASSWORD;else process.env.ORBIT_PASSWORD=prior});
  const {base,join}=await service(t);
  for(const path of ['/','/Orbit.apk']){
    const res=await fetch(base+path,{method:'HEAD'});
    assert.equal(res.status,200);
    assert.equal(res.headers.get('www-authenticate'),null);
    assert.equal(res.headers.get('set-cookie'),null);
  }
  assert.equal((await read(join('mac'))).type,'ready');
});
