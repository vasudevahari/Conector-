import {clipboard} from './sync.js';
import {Link,paint} from './link.js';
const $=id=>document.getElementById(id), text=(id,value)=>$(id).textContent=value;
const el=(tag,value)=>{const n=document.createElement(tag);n.textContent=value;return n};
for(const i of document.querySelectorAll('[data-i]'))i.innerHTML='<svg aria-hidden="true"><use href="/icons.svg#'+i.dataset.i+'"/></svg>';
let link,clock,retry,notice,outgoing,incoming,urls=[],queue=[],held=0;
const sync=clipboard($('syncButton'),$('syncStatus'),p=>link.send(p),on=>$('stopSync').hidden=!on);
$('stopSync').onclick=()=>$('syncButton').click();
let banners=false;
const live=new Map();
function clearBanners(){for(const n of live.values())n.close();live.clear()}
$('banners').onclick=async()=>{
  if(banners){banners=false;clearBanners()}
  else if(!window.Notification||await Notification.requestPermission()!=='granted')return toast('Allow notifications in your browser and macOS settings.');
  else if(link.connected)banners=true;
  text('banners',banners?'Stop Mac banners':'Enable Mac banners');
};
const filterAlerts=()=>{for(const line of $('notices').children)line.hidden=!line.textContent.toLowerCase().includes($('searchAlerts').value.trim().toLowerCase())};
$('searchAlerts').oninput=filterAlerts;
function banner(p){
  if(!banners||p.initial||document.hasFocus()&&!$('alerts').hidden)return;
  try{
    const n=new Notification('Orbit · '+p.app,{body:'New notification on Android',tag:p.id});
    live.set(p.id,n);
    n.onclick=()=>{window.focus();tab('alerts');n.close()};
    n.onclose=()=>{if(live.get(p.id)===n)live.delete(p.id)};
  }catch{toast('Mac banners are unavailable in this browser.')}
}
function toast(s){text('toast',s);$('toast').hidden=false;clearTimeout(notice);notice=setTimeout(()=>$('toast').hidden=true,4300)}
function info(title,lines){
  text('infoTitle',title);
  $('details').replaceChildren(...lines.map(v=>el('p',v)));$('info').showModal();
}
$('help').onclick=()=>info('How to connect',[
  '1. Install Orbit on your Android phone. Get Android app downloads the APK. You can also open this same website on Android to download it directly.',
  '2. In Orbit, tap Scan QR code. Scan the code on your Mac. Check the website address and matching four characters, then tap Connect.',
  '3. Keep this tab open. To share your screen, camera or notifications, turn them on in the Android app.',
  'Trouble connecting? Try both devices on the same Wi-Fi. A local test website on localhost needs a USB development connection. For regular phone use, open the deployed HTTPS site.'
]);
$('privacy').onclick=()=>info('Privacy & security',[
  'Pair only with your own Mac on a website you trust. A QR code is a temporary invitation. Keep it private.',
  'The server exchanges connection details. WebRTC encrypts your transfers, including when a relay is needed. Network services may see your IP address.',
  'An approved Mac can ring your phone and control playback. Screen and camera sharing start on your phone. Notifications are optional. Keep sensitive apps out of shared views.',
  'Disconnect to end this session and clear the tab. Files you already saved and copied text remain on your devices.'
]);
$('close').onclick=()=>$('info').close();
$('info').onclick=e=>{if(e.target===$('info'))$('info').close()};
function tab(id){
  for(const node of document.querySelectorAll('[data-tab]')){
    const active=node.dataset.tab===id;
    node.classList.toggle('chosen',active);node.setAttribute('aria-pressed',active);
    $(node.dataset.tab).hidden=!active;
  }
  if(id==='alerts')$('badge').hidden=true;
}
document.querySelectorAll('[data-tab]').forEach(n=>n.onclick=()=>tab(n.dataset.tab));
function status(message){
  $('qr').hidden=true;$('pending').hidden=false;text('pending',message);clearInterval(clock);
  text('counter','New code');text('code','Only pair devices you trust');
}
function start(){
  clearTimeout(retry);link?.close();status('Preparing your code…');$('refresh').disabled=false;
  if(!window.isSecureContext||!crypto.subtle)return status('Open the secure HTTPS website to pair.');
  if(!window.RTCPeerConnection)return status('Open Orbit in a browser with WebRTC support.');
  try{link=new Link({
    code(url,code,life){
      paint($('qr'),url);$('qr').hidden=false;$('pending').hidden=true;
      text('code','Match '+code+' on your phone');
      const expires=Date.now()+life;
      function tick(){
        const n=Math.max(0,Math.ceil((expires-Date.now())/1000));
        text('counter','Refreshes in '+Math.floor(n/60)+':'+String(n%60).padStart(2,'0'));
        if(!n)start();
      }
      clock=setInterval(tick,500);tick();
    },
    wait(){status('Connecting to your phone…');text('counter','Cancel and refresh')},
    open(){
      clearInterval(clock);$('dash').hidden=$('disconnect').hidden=false;$('pair').hidden=$('apk').hidden=true;
      tab('files');text('route','Encrypted');text('model','Android');text('power','Reading battery…');
      $('clear').click();displayVideo(false);document.title='Orbit · Connected';
    },
    track(stream){$('video').srcObject=stream},
    route(relay){text('route',relay?'Via relay':'Direct link')},
    data:receive,
    end(reason){
      if(!$('dash').hidden){if(reason)toast(reason);reset();return}
      if(!reason)return start();
      status(reason);retry=setTimeout(start,6500);
    }
  })}catch{status('Could not start pairing. Try again.')}
}
function reset(){
  sync.reset();banners=false;clearBanners();text('banners','Enable Mac banners');
  $('searchAlerts').value='';text('alertStatus','Waiting for phone approval.');
  link?.close();$('dash').hidden=$('disconnect').hidden=true;$('pair').hidden=$('apk').hidden=false;
  document.title='Orbit · Connect your Android';$('video').srcObject=null;
  for(const id of ['note','sms','number','file'])$(id).value='';
  for(const url of urls)URL.revokeObjectURL(url);
  $('transfers').replaceChildren(el('p','Files you share will appear here.'));
  $('notes').replaceChildren(el('p','Use Send text manually in the Android app to share a note.'));
  $('notices').replaceChildren();urls=[];held=0;outgoing=incoming=null;queue=[];start();
}
$('refresh').onclick=start;
$('disconnect').onclick=()=>{link.send({t:'bye'});reset()};
window.addEventListener('pagehide',()=>link?.close());
window.addEventListener('pageshow',e=>{if(e.persisted)reset()});
function row(id,title,content){
  const parent=$(id);parent.querySelector(':scope>p')?.remove();
  const line=el('div',''),box=el('div',''),detail=el('p',content);
  box.append(el('b',title),detail);line.append(box);parent.prepend(line);
  if(parent.children.length>80)parent.lastChild.remove();
  return {line,detail};
}
function action(line,label,run){
  const b=el('button',label);b.className='btn';b.onclick=run;line.append(b);return b;
}
function displayVideo(on){
  $('video').hidden=$('full').disabled=$('stop').disabled=!on;$('vidHint').hidden=on;
  if(on){tab('mirror');$('video').play().catch(()=>toast('Click the video to start viewing.'))}
}
$('video').onclick=()=>$('video').play();
$('full').onclick=()=>{const v=$('video');if(v.requestFullscreen)v.requestFullscreen().catch(()=>toast('Full screen unavailable.'));else v.webkitEnterFullscreen?.()};
$('stop').onclick=()=>link.send({t:'stop'});
$('clear').onclick=()=>{clearBanners();$('badge').hidden=true;$('notices').replaceChildren(el('p','No alerts to show.'))};
for(const n of document.querySelectorAll('[data-cmd]'))n.onclick=()=>link.send({t:n.dataset.cmd});
$('sendNote').onclick=()=>{
  if(!$('note').value.trim())return toast('Enter some text first.');
  link.send({t:'note',text:$('note').value});$('note').value='';
};
$('draft').onclick=()=>{
  const number=$('number').value.trim(),body=$('sms').value.trim();
  if(!/^\+?[\d ()-]{3,25}$/.test(number)||!body)return toast('Enter the number and message.');
  link.send({t:'draft',number,text:body});toast('Review the draft on Android.');
};
const limit=100*1024*1024, size=n=>n<1024?n+' B':n<1048576?(n/1024).toFixed(1)+' KB':(n/1048576).toFixed(1)+' MB';
function addFiles(list){
  for(const file of list)if(file.size<=limit)queue.push(file);else toast('Skipped a file above 100 MB.');
  next();
}
function next(){
  if(outgoing||!queue.length)return;
  const file=queue.shift(),item=row('transfers',file.name,'Waiting for approval on phone · '+size(file.size));
  outgoing={file,...item,id:crypto.randomUUID()};
  link.send({t:'file',id:outgoing.id,name:file.name.slice(0,200),size:file.size});
}
async function stream(job){
  const l=link;job.started=true;
  try{
    for(let pos=0;pos<job.file.size;pos+=12288){
      while(l===link&&l.dc.bufferedAmount>262144)await new Promise(r=>setTimeout(r,20));
      if(l!==link||job!==outgoing)return;
      const data=await job.file.slice(pos,pos+12288).arrayBuffer();
      if(l!==link||job!==outgoing)return;
      l.send(data);job.detail.textContent='Sending · '+Math.round(100*(pos+data.byteLength)/job.file.size)+'%';
    }
    l.send({t:'end',id:job.id});
  }catch{l.fail('Could not read file.')}
}
$('choose').onclick=()=>$('file').click();
$('file').onchange=()=>{addFiles($('file').files);$('file').value=''};
const drop=$('drop');
for(const n of ['dragover','drop','dragleave'])drop.addEventListener(n,e=>{
  e.preventDefault();drop.classList.toggle('drag',n==='dragover');
  if(n==='drop')addFiles(e.dataTransfer.files)
});
function receive(p){
  if(p instanceof ArrayBuffer){
    if(!incoming||incoming.count+p.byteLength>incoming.size)throw Error();
    incoming.chunks.push(p);incoming.count+=p.byteLength;
    incoming.detail.textContent='Receiving · '+size(incoming.count)+' of '+size(incoming.size);
    return;
  }
  switch(p.t){
    case 'phone':text('model',p.model);text('power',p.battery+'%'+(p.charging?' · Charging':' · Battery'));break;
    case 'bye':reset();toast('Phone disconnected.');break;
    case 'message':toast(p.text);break;
    case 'video':displayVideo(p.active);break;
    case 'features':case 'clip':case 'clipReady':case 'sync':sync.receive(p);break;
    case 'alerts':
      text('alertStatus',p.enabled?'Sharing current and new alerts.':'Sharing is off.');
      if(!p.enabled)$('clear').click();break;
    case 'remove':case 'alert':{
      const old=Array.from($('notices').children).find(n=>n.dataset.key===p.id);
      old?.remove();
      if(p.t==='remove'){live.get(p.id)?.close();break}
      const {line}=row('notices',p.app+' · '+p.title,p.text);
      line.dataset.key=p.id;filterAlerts();banner(p);
      if(p.reply)action(line,'Reply',()=>{
        const value=prompt('Reply to '+p.title);
        if(value?.trim())link.send({t:'reply',id:p.id,text:value.slice(0,1500)});
      });
      if($('alerts').hidden)$('badge').hidden=false;break;
    }
    case 'note':{
      const {line}=row('notes',new Date().toLocaleTimeString(),p.text);
      action(line,'Copy',async()=>{try{await navigator.clipboard.writeText(p.text);toast('Copied.')}catch{toast('Select the text to copy it.')}});
      toast('New text in Clipboard.');break;
    }
    case 'accept':if(outgoing?.id===p.id&&!outgoing.started)stream(outgoing);break;
    case 'decline':case 'saved':
      if(outgoing?.id===p.id){
        outgoing.detail.textContent=(p.t==='saved'?'Saved on Android':'Not saved')+' · '+size(outgoing.file.size);
        outgoing=null;next();
      }break;
    case 'file':
      if(incoming||!Number.isSafeInteger(p.size)||p.size<0||p.size>limit||held+p.size>2*limit){
        link.send({t:'decline',id:p.id});toast('Transfer limit reached. Reconnect to clear memory.');break;
      }
      incoming={...row('transfers',p.name,'Receiving…'),size:p.size,count:0,name:p.name,id:p.id,chunks:[]};
      link.send({t:'accept',id:p.id});break;
    case 'end':{
      if(!incoming||incoming.id!==p.id||incoming.count!==incoming.size)throw Error();
      const a=el('a','Save');a.className='btn';a.download=incoming.name;
      const mime=({jpg:'image/jpeg',jpeg:'image/jpeg',png:'image/png',gif:'image/gif',webp:'image/webp',mp4:'video/mp4',webm:'video/webm',mov:'video/quicktime',mp3:'audio/mpeg',wav:'audio/wav',ogg:'audio/ogg',m4a:'audio/mp4'})[incoming.name.split('.').pop().toLowerCase()];
      a.href=URL.createObjectURL(new Blob(incoming.chunks,{type:typeof mime==='string'?mime:'application/octet-stream'}));
      if(typeof mime==='string'){
        const kind=mime.split('/')[0],player=el(kind==='image'?'img':kind,'');
        player.className='preview';player.controls=true;player.preload='metadata';player.alt=incoming.name;
        player.src=a.href;incoming.detail.parentElement.append(player);
      }
      urls.push(a.href);held+=incoming.size;incoming.line.append(a);
      incoming.detail.textContent='Received · '+size(incoming.size)+' · Save before disconnecting';
      link.send({t:'saved',id:p.id});incoming=null;toast('File received in File transfer.');break;
    }
  }
}
start();
