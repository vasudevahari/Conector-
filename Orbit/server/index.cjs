'use strict';
const http = require('node:http');
const path = require('node:path');
const fs = require('node:fs');
const crypto = require('node:crypto');
const {WebSocketServer, WebSocket} = require('ws');

const web = path.join(__dirname,'../mac-web');
const apk = path.join(__dirname,'../install/Orbit.apk');
const types = {'.html':'text/html; charset=utf-8','.js':'text/javascript; charset=utf-8',
  '.css':'text/css','.svg':'image/svg+xml','.woff2':'font/woff2'};
const inviteMs = 150000;

function iceConfig() {
  const servers = [{urls:process.env.STUN_URL || 'stun:stun.l.google.com:19302'}];
  if(process.env.TURN_URL && process.env.TURN_SECRET) {
    const username = Math.floor(Date.now()/1000 + 3600)+':'+crypto.randomBytes(10).toString('hex');
    servers.push({urls:process.env.TURN_URL, username,
      credential:crypto.createHmac('sha1',process.env.TURN_SECRET).update(username).digest('base64')});
  }
  return servers;
}
function createOrbit(password=process.env.ORBIT_PASSWORD) {
  const rooms = new Map();
  // Optional private deployment. The Android socket joins only an existing one-use room.
  const cookie='orbit_session='+crypto.randomBytes(32).toString('hex');
  function authorized(req) {
    if(!password)return true;
    const expected=Buffer.from('Basic '+Buffer.from('orbit:'+password).toString('base64'));
    const presented=Buffer.from(req.headers.authorization||'');
    return (req.headers.cookie||'').split(/;\s*/).includes(cookie) ||
      (expected.length===presented.length && crypto.timingSafeEqual(expected,presented));
  }
  const server = http.createServer((req,res)=>{
    res.setHeader('Content-Security-Policy',"default-src 'self'; connect-src 'self' wss: ws:; img-src 'self' blob: data:; media-src 'self' blob:; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
    res.setHeader('Referrer-Policy','no-referrer');
    res.setHeader('X-Content-Type-Options','nosniff');
    res.setHeader('Cache-Control','no-store');
    res.setHeader('Permissions-Policy','camera=(), microphone=(), geolocation=()');
    if(!['GET','HEAD'].includes(req.method)) return res.writeHead(405).end();
    const url=req.url.split('?')[0];
    if(url==='/healthz') return res.writeHead(200,{'Content-Type':'text/plain'}).end('ok');
    if(!authorized(req))return res.writeHead(401,{'WWW-Authenticate':'Basic realm="Orbit"'}).end('Sign in to Orbit');
    if(password && (url==='/'||url==='/index.html'))res.setHeader('Set-Cookie',cookie+'; Path=/; Secure; HttpOnly; SameSite=Strict');
    const name=url==='/'?'index.html':url.slice(1), isAPK=url==='/Orbit.apk';
    if(!isAPK && (!/^[\w.-]+$/.test(name)||!types[path.extname(name)])) return res.writeHead(404).end();
    const file=isAPK?apk:path.join(web,name);
    fs.stat(file,(err,stat)=>{
      if(err||!stat.isFile())return res.writeHead(404).end('Not found');
      if(isAPK)res.setHeader('Content-Disposition','attachment; filename="Orbit.apk"');
      res.writeHead(200,{'Content-Length':stat.size,'Content-Type':isAPK?'application/vnd.android.package-archive':types[path.extname(name)]});
      if(req.method==='HEAD')return res.end();
      fs.createReadStream(file).on('error',()=>res.destroy()).pipe(res);
    });
  });
  const wss = new WebSocketServer({noServer:true, maxPayload:65536,perMessageDeflate:false});
  server.on('upgrade',(req,socket,head)=>{
    if(req.url!=='/pair'||wss.clients.size>=300) return socket.destroy();
    if(req.headers.origin){
      try {
        const origin=new URL(req.headers.origin);
        if(process.env.PUBLIC_ORIGIN ? origin.origin!==process.env.PUBLIC_ORIGIN :
          origin.host!==req.headers.host) return socket.destroy();
      } catch {return socket.destroy()}
    }
    wss.handleUpgrade(req,socket,head,ws=>wss.emit('connection',ws,req));
  });
  function tell(s,obj){if(s?.readyState===WebSocket.OPEN)s.send(JSON.stringify(obj))}
  function finish(room,reason) {
    if(rooms.get(room.id)!==room)return;
    rooms.delete(room.id); clearTimeout(room.timer);
    for(const s of [room.mac,room.phone]) if(s?.readyState===WebSocket.OPEN)s.close(1000,reason);
  }
  wss.on('connection',(s,req)=>{
    let room,role,count=0, began=Date.now();
    s.live=true; s.on('pong',()=>s.live=true);
    const timeout=setTimeout(()=>s.close(1008,'Join timeout'),8000);
    s.on('error',()=>s.terminate());
    s.on('close',()=>{clearTimeout(timeout);if(room)finish(room,'Peer left')});
    s.on('message',(buf,binary)=>{
      if(Date.now()-began>5000){count=0;began=Date.now()}
      if(binary||++count>100)return s.close(1008,'Invalid request');
      let msg;
      try {msg=JSON.parse(buf)} catch {return s.close(1007,'Bad JSON')}
      if(!msg||typeof msg!=='object')return s.close(1008,'Invalid request');
      if(!room) {
        const {id,role:r}=msg;
        if(typeof id!=='string'||!/^[a-f0-9]{32}$/.test(id))return s.close(1008,'Bad code');
        role=r;clearTimeout(timeout);
        if(r==='mac' && req.headers.origin && authorized(req) && !rooms.has(id)){
          room={id,mac:s}; rooms.set(id,room);
          room.timer=setTimeout(()=>finish(room,'Expired'),inviteMs);
          tell(s,{type:'ready',life:inviteMs});
        } else if(r==='phone' && rooms.has(id) && !rooms.get(id).phone) {
          room=rooms.get(id);room.phone=s;
          clearTimeout(room.timer);room.timer=setTimeout(()=>finish(room,'Signaling complete'),75000);
          tell(s,{type:'joined',ice:iceConfig()});tell(room.mac,{type:'joined',ice:iceConfig()});
        } else s.close(1008,'Code unavailable');
        return;
      }
      // Only pass authenticated signaling envelopes. Files and controls use the peer connection.
      if(!room.phone||typeof msg.body!=='string'||typeof msg.mac!=='string'||!/^[0-9a-f]{64}$/.test(msg.mac))
        return s.close(1008,'Invalid packet');
      tell(role==='mac'?room.phone:room.mac,{type:'signal',body:msg.body,mac:msg.mac});
    });
  });
  const ticker=setInterval(()=>{for(const s of wss.clients){if(!s.live)s.terminate();else{s.live=false;s.ping()}}},25000);
  ticker.unref();
  server.on('close',()=>{clearInterval(ticker);for(const room of rooms.values())finish(room,'Shutdown');wss.close()});
  return server;
}
if(require.main===module){
  const port=Number(process.env.PORT||3000);
  createOrbit().listen(port,process.env.HOST||'127.0.0.1',()=>console.log('Orbit listening on port '+port));
}
module.exports={createOrbit};
