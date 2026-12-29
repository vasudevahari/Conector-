package app.orbit.link;

import android.content.*;
import android.os.PersistableBundle;
import android.widget.*;
import static app.orbit.link.Peer.packet;

/** Per-connection, consent-based plain text sync. Never reads a background clipboard. */
final class Sync {
    final Main app;
    final Peer peer;
    final ClipboardManager manager;
    final TextView status;
    final Button stop;
    final ClipboardManager.OnPrimaryClipChangedListener listener=this::check;
    boolean enabled;
    long seen;
    String pending,last;

    Sync(Main app,LinearLayout box){
        this.app=app;peer=app.peer;manager=app.getSystemService(ClipboardManager.class);
        status=app.label(box,"Start automatic text sync in the Mac Clipboard tab.",14,app.sub,12);
        stop=app.button(box,"Stop clipboard sync",false,this::stop);
        stop.setVisibility(8);
    }
    void request(){
        if(enabled){peer.send(packet("sync","enabled",true));return;}
        app.approve("Sync copied text with this Mac?",
            "New text copied on either device will replace the other clipboard when Orbit has focus. This could include private text. Pause before copying passwords or codes. Media stays in File transfer.",
            "Enable sync",()->{
                if(app.sync!=this)return;
                seen=System.currentTimeMillis();
                enabled=true;stop.setVisibility(0);
                manager.addPrimaryClipChangedListener(listener);
                status.setText("Sync on · Return to Orbit after copying in another app.");
                peer.send(packet("sync","enabled",true));
            },this::stop);
    }
    void stop(){
        if(enabled)manager.removePrimaryClipChangedListener(listener);
        enabled=false;pending=last=null;stop.setVisibility(8);
        status.setText("Clipboard sync off. Enable it on your Mac.");
        peer.send(packet("sync","enabled",false));
    }
    void receive(String value){
        if(!enabled||value.isEmpty()||value.length()>7000)return;
        pending=value;check();
    }
    void check(){
        if(!enabled||!app.hasWindowFocus()||!app.resumed||app.sync!=this)return;
        try{
            ClipDescription desc=manager.getPrimaryClipDescription();
            if(desc!=null&&desc.getTimestamp()>seen){
                seen=desc.getTimestamp();
                PersistableBundle extras=desc.getExtras();
                boolean sensitive=extras!=null&&extras.getBoolean("android.content.extra.IS_SENSITIVE",false);
                if(!sensitive&&desc.hasMimeType("text/*")){
                    ClipData data=manager.getPrimaryClip();
                    if(data!=null&&data.getItemCount()==1&&data.getItemAt(0).getText()!=null){
                        String value=data.getItemAt(0).getText().toString();
                        if(!value.equals(last)&&!value.isEmpty()){
                            pending=null;last=value;
                            if(value.length()>7000||value.matches("(?is).*(\\b[0-9]{4,8}\\b|password|passcode|verification code|\\botp\\b).*")){
                                status.setText("Sync on · Skipped long or potentially sensitive text.");return;
                            }
                            peer.send(packet("clip","text",value));
                            status.setText("Sync on · Copied to Mac when Orbit has focus.");
                        }
                    }
                }
            }
            if(pending!=null){
                last=pending;pending=null;
                manager.setPrimaryClip(ClipData.newPlainText("Orbit",last));
                status.setText("Sync on · Ready to paste on this phone.");
                peer.send(packet("clipReady"));
            }
        }catch(SecurityException ex){status.setText("Clipboard unavailable. Reopen Orbit.");}
    }
}
