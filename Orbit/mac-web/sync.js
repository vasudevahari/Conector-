// Keep one current value in memory, never a clipboard history.
export function clipboard(button,label,send,changed=()=>{}) {
  let mode='off',last='',pending=null,epoch=0,busy=false,interval,available=false;
  const show=s=>label.textContent=s;
  const clipboard=navigator.clipboard;
  function stop(){
    epoch++;mode='off';changed(false);pending=null;last='';busy=false;clearInterval(interval);
    button.textContent='Enable text sync';
    show(available?'Off for this session.':'Automatic sync needs Orbit 1.1 on Android.');
  }
  async function sample(){
    if(mode!=='on'||!document.hasFocus()||busy)return;
    const gen=epoch;
    busy=true;
    try{
      const value=await clipboard.readText();
      if(gen!==epoch||!document.hasFocus())return;
      if(value!==last){
        last=value;
        if(value){
          pending=null;
          if(value.length>7000||/\b\d{4,8}\b|password|passcode|verification code|\botp\b/i.test(value)){
            show('Sync on · Skipped long or potentially sensitive text.');return;
          }
          send({t:'clip',text:value});show('Sync on · Waiting for Orbit on Android.');
        }
      }
      if(pending!==null){
        const next=pending;pending=null;
        await clipboard.writeText(next);
        if(gen===epoch){last=next;show('Sync on · Ready to paste on your Mac.')}
      }
    }catch{
      if(gen===epoch&&document.hasFocus()){
        stop();send({t:'syncOff'});show('Sync paused. Allow clipboard access in Chrome and try again.');
      }
    }finally{if(gen===epoch)busy=false}
  }
  button.onclick=async()=>{
    if(mode!=='off'){stop();send({t:'syncOff'});return}
    if(!available){show('Install the latest APK from this site and reconnect.');return}
    if(!clipboard?.readText||!clipboard.writeText){show('Use Chrome on the HTTPS site.');return}
    const gen=++epoch;mode='waiting';button.textContent='Cancel sync';
    try{
      const initial=await clipboard.readText();
      if(epoch!==gen)return;
      last=initial;show('Approve clipboard sync on the phone.');
      send({t:'syncRequest'});
    }catch{if(epoch===gen){stop();show('Allow clipboard access in Chrome to enable sync.')}}
  };
  window.addEventListener('focus',sample);
  clipboard?.addEventListener('clipboardchange',sample);
  return {
    reset(){available=false;stop()},
    receive(p){
      if(p.t==='features'){available=!!p.sync;if(mode==='off')stop();return}
      if(p.t==='sync'){
        if(!p.enabled){stop();return}
        if(mode!=='waiting'){if(mode==='off')send({t:'syncOff'});return}
        mode='on';changed(true);button.textContent='Stop text sync';show('Sync on · Copy text, return to Orbit, then paste.');
        interval=setInterval(sample,'onclipboardchange' in clipboard?2000:650);
      }
      if(mode!=='on')return;
      if(p.t==='clipReady')show('Sync on · Ready to paste on Android.');
      if(p.t==='clip'&&typeof p.text==='string'&&p.text.length<=7000){
        pending=p.text;show('Sync on · Return to this tab to receive text.');sample();
      }
    }
  };
}
