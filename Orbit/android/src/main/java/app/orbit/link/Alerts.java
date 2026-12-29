package app.orbit.link;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.service.notification.*;
import java.util.*;
import org.json.JSONObject;

public class Alerts extends NotificationListenerService {
    static Alerts instance;
    private final LinkedHashMap<String,Notification.Action> replies=new LinkedHashMap<>();
    private final HashMap<String,String> keys=new HashMap<>();
    public void onListenerConnected(){instance=this;}
    public void onListenerDisconnected(){
        if(Main.current!=null&&Main.current.shareAlerts)Main.current.setSharing(false);
        clear();instance=null;
    }
    void snapshot(){
        try{
            StatusBarNotification[] list=getActiveNotifications();
            if(list!=null)for(int i=Math.min(80,list.length)-1;i>=0;i--)forward(list[i],true);
        }catch(SecurityException e){if(Main.current!=null)Main.current.setSharing(false);}
    }
    void clear(){replies.clear();keys.clear();}
    static String trim(CharSequence value){
        if(value==null)return "";
        return value.subSequence(0,Math.min(650,value.length())).toString();
    }
    public void onNotificationRemoved(StatusBarNotification s){
        String id=keys.remove(s.getKey());
        if(id!=null){
            replies.remove(id);
            Main m=Main.current;
            if(m!=null&&m.shareAlerts&&m.peer!=null)m.peer.send(Peer.packet("remove","id",id));
        }
    }
    public void onNotificationPosted(StatusBarNotification s){forward(s,false);}
    private void forward(StatusBarNotification s,boolean initial){
        Main m=Main.current;
        if(m==null||!m.shareAlerts||m.peer==null||s.getPackageName().equals(getPackageName()))return;
        Notification n=s.getNotification();
        if(n.visibility==Notification.VISIBILITY_SECRET||(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0)return;
        String title=trim(n.extras.getCharSequence(Notification.EXTRA_TITLE)),body=trim(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        if((title+body).isEmpty()||(title+" "+body).matches("(?is).*(\\b[0-9]{4,8}\\b|verification code|password|passcode|\\botp\\b).*"))return;
        String name=s.getPackageName();
        try{name=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(name,0)).toString();}catch(Exception ignored){}
        String id=keys.computeIfAbsent(s.getKey(),k->UUID.randomUUID().toString());
        replies.remove(id);
        if(n.actions!=null)for(Notification.Action a:n.actions){
            if(a.getRemoteInputs()==null||a.actionIntent==null)continue;
            for(RemoteInput input:a.getRemoteInputs())if(input.getAllowFreeFormInput()){
                if(replies.size()>=60){String old=replies.keySet().iterator().next();replies.remove(old);}
                replies.put(id,a);keys.put(s.getKey(),id);break;
            }
            if(replies.containsKey(id))break;
        }
        m.peer.send(Peer.packet("alert","initial",initial,"app",name,"title",title,"text",body,"reply",replies.containsKey(id),"id",id));
    }
    void reply(Main m,JSONObject obj){
        String id=obj.optString("id"),text=obj.optString("text");
        Notification.Action a=replies.get(id);
        if(a==null||text.isEmpty()||text.length()>1500){m.message("Reply no longer available.");return;}
        m.confirmReply(a,text,id);
    }
    void submit(Main m,Notification.Action a,String text,String id){
        if(!m.shareAlerts||replies.remove(id)!=a)return;

        try{
            Intent i=new Intent();Bundle b=new Bundle();
            for(RemoteInput r:a.getRemoteInputs())if(r.getAllowFreeFormInput())b.putCharSequence(r.getResultKey(),text);
            RemoteInput.addResultsToIntent(a.getRemoteInputs(),i,b);
            a.actionIntent.send(this,0,i);m.message("Reply passed to Android.");
        }catch(Exception e){m.message("The app did not accept the reply.");}
    }
}
