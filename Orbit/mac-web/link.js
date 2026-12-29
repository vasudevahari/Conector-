import {create} from './qr.js';
const hex = a=>Array.from(new Uint8Array(a),v=>v.toString(16).padStart(2,'0')).join('');
const bytes = s=>new TextEncoder().encode(s);
const random = n=>hex(crypto.getRandomValues(new Uint8Array(n)));
export function paint(canvas,url){
  const m=create(url,{errorCorrectionLevel:'M'}).modules;
  const k=12;
  canvas.height=canvas.width=(m.size+8)*k;
  const width=(m.size+8)*Math.max(3,Math.floor(278/(m.size+8)));
  canvas.style.width=width+"px";
  const ctx=canvas.getContext('2d');
  ctx.fillStyle='#fff';ctx.fillRect(0,0,canvas.width,canvas.height);
  ctx.fillStyle='#151327';
  for(let y=0;y<m.size;y++)for(let x=0;x<m.size;x++)if(m.get(y,x))ctx.fillRect((x+4)*k,(y+4)*k,k,k);
}
export class Link {
  constructor(events){
    this.events=events;
    this.id=random(16);this.secret=random(24);
    this.key=crypto.subtle.importKey('raw',bytes(this.secret),{name:'HMAC',hash:'SHA-256'},false,['sign','verify']);
    this.socket=new WebSocket(location.origin.replace(/^http/,'ws')+'/pair');
    this.socket.onopen=()=>this.socket.send(JSON.stringify({role:'mac',id:this.id}));
    let queue=Promise.resolve();
    this.socket.onmessage=e=>{queue=queue.then(()=>this.receive(JSON.parse(e.data))).catch(()=>this.fail('Could not verify this connection.'))};
    this.socket.onclose=e=>{if(!this.connected)this.fail(e.reason==='Expired'?'':'Pairing interrupted. Please try again.')};
    this.alarm=setTimeout(()=>this.fail('Server unavailable.'),12000);
  }
  async signal(obj){
    const body=JSON.stringify(obj);
    const mac=hex(await crypto.subtle.sign('HMAC',await this.key,bytes(this.id+'|mac|'+body)));
    if(this.socket.readyState===1)this.socket.send(JSON.stringify({body,mac}));
  }
  async receive(m){
    if(this.finished)return;
    if(m.type==='ready'){
      clearTimeout(this.alarm);
      const url='orbit://pair?'+new URLSearchParams({server:location.origin,id:this.id,key:this.secret});
      this.events.code(url,this.secret.slice(0,4).toUpperCase(),m.life);
      return;
    }
    if(m.type==='joined'){
      this.events.wait();
      this.alarm=setTimeout(()=>this.fail('Phone did not connect. Scan a new code.'),38000);
      const pc=this.pc=new RTCPeerConnection({iceServers:m.ice});
      this.pending=[];
      pc.onicecandidate=e=>{if(e.candidate)this.signal({ice:e.candidate.toJSON()})};
      pc.ontrack=e=>this.events.track(new MediaStream([e.track]));
      pc.onconnectionstatechange=()=>{
        if(pc.connectionState==='failed')this.fail('The network blocked this connection. Try the same Wi-Fi or configure TURN.');
      };
      pc.addTransceiver('video',{direction:'recvonly'});
      const dc=this.dc=pc.createDataChannel('orbit');
      dc.binaryType='arraybuffer';
      dc.onopen=()=>{
        this.connected=true;clearTimeout(this.alarm);this.events.open();
        this.last=Date.now();
        this.beat=setInterval(()=>{
          if(Date.now()-this.last>55000)return this.fail('Phone stopped responding.');
          this.send({t:'ping'});
        },12000);
        pc.getStats().then(stats=>stats.forEach(v=>{
          if(v.type==='candidate-pair'&&v.nominated&&v.state==='succeeded')
            this.events.route([v.localCandidateId,v.remoteCandidateId].some(id=>stats.get(id)?.candidateType==='relay'));
        })).catch(()=>{});
      };
      dc.onmessage=e=>{
        this.last=Date.now();
        try{this.events.data(typeof e.data==='string'?JSON.parse(e.data):e.data)}
        catch{this.fail('Unexpected data. Connection closed.')}
      };
      dc.onclose=()=>this.fail('Phone disconnected.');
      const offer=await pc.createOffer();await pc.setLocalDescription(offer);
      await this.signal({sdp:offer.sdp});
      return;
    }
    if(m.type!=='signal'||!this.pc)throw Error();
    const valid=await crypto.subtle.verify('HMAC',await this.key,Uint8Array.from(m.mac.match(/../g),h=>parseInt(h,16)),bytes(this.id+'|phone|'+m.body));
    if(!valid)throw Error();
    const packet=JSON.parse(m.body);
    if(packet.sdp){
      if(this.pc.remoteDescription)throw Error();
      await this.pc.setRemoteDescription({type:'answer',sdp:packet.sdp});
      for(const c of this.pending)await this.pc.addIceCandidate(c);
      this.pending=[];
    }else if(packet.ice){
      if(this.pc.remoteDescription)await this.pc.addIceCandidate(packet.ice);
      else this.pending.push(packet.ice);
    }
  }
  send(o){
    if(this.dc?.readyState!=='open')return false;
    this.dc.send(o instanceof ArrayBuffer?o:JSON.stringify(o));
    return true;
  }
  fail(why){if(!this.finished){this.close();this.events.end(why)}}
  close(){
    this.finished=true;clearTimeout(this.alarm);clearInterval(this.beat);
    this.socket.close();this.dc?.close();this.pc?.close();
  }
}
